# CarLink Architecture

## Overview

CarLink is a **modular monolith** — a single deployable Spring Boot service
structured into cohesive module packages, kept deliberately separate so they
can later be extracted into services if needed.

## Why a modular monolith?

- Simpler operations (one JVM, one deployable).
- Transactional integrity across modules without distributed-consistency pain.
- Clear package boundaries preserve the discipline of service decomposition.

## Module map

```
com.carlink
├── auth          → registration, login, JWT issuance/refresh, password reset
├── user          → profile management
├── vehicle       → vehicle CRUD (owned resources)
├── qr            → secure token + QR image generation/lifecycle
├── contact       → public "contact us" form (delivered to the business mailbox)
├── conversation  → Conversation / Message persistence & expiry
├── order         → guest sticker orders (QR purchase flow) + shared pricing
├── promo         → promo codes: admin CRUD, public check, atomic redeem at checkout
├── sticker       → sticker issuance + owner activation
├── renewal       → yearly plan, grace period, renewal orders, reminder e-mails
├── notification  → delivery abstractions (email, SMS, WhatsApp) + adapters
├── privacy       → phone-number encryption at rest, data retention
├── admin         → admin dashboard endpoints & stats
├── security      → JWT filter, rate limiting, anti-spam, CORS
└── common        → shared config, exceptions, DTOs, base entities
```

Each module follows the layering:

```
Controller → Service → Repository
              │
              ├── Mapper (entity ⇄ DTO)
              ├── Entity
              └── Exception
```

## Key design decisions

### QR tokens
- Public token = 12 bytes (96 bits) from a `SecureRandom`, rendered as 16
  unpadded Base64URL characters (`TokenGenerator.generateUrlSafe`,
  `carlink.qr.token-bytes`), so the QR link is short and the code less dense.
  Tokens issued earlier (32 bytes, 43 characters) stay valid: only the hash is
  stored, whatever the length.
- Only `SHA-256(token)` is stored (hex digest). Raw tokens are returned once at
  generation.
- QR encodes `{baseUrl}/c/{token}` only.
- Regenerating deactivates the previous QR (partial unique index guarantees
  one active QR per vehicle).
- Sticker tokens follow the same scheme and the same one-time rule (see
  `docs/security.md`).

### Delivery channels
Two parallel abstractions, both in `notification`, so the submission flows never
depend on a transport:

```
notification/email/    EmailSender         → LogEmailSender | SmtpEmailSender
notification/contact/  ContactChannelSender → LogContactChannelSender | TelnyxContactChannelSender
notification/contact/  AnonymousCallSender  → LogAnonymousCallSender  | TelnyxAnonymousCallSender
notification/telnyx/   TelnyxClient bean (built only when carlink.contact.provider=telnyx)
```

`carlink.contact.provider` selects the implementation (`mock` default, `telnyx` live).

**Two providers exist.** The default `mock` provider logs and never reaches a
phone. With `carlink.contact.provider=telnyx`, `TelnyxContactChannelSender`
sends the visitor's message by **SMS** through the Telnyx Messages API, and
`TelnyxAnonymousCallSender` places the alert call on a Call Control connection,
playing a static clip (`TELNYX_VOICE_AUDIO_URL`). WhatsApp is intentionally not
implemented: Telnyx only allows free-text WhatsApp inside a 24-hour window the
owner must open first, which an unprompted QR scan cannot. Both providers receive
the owner phone but never log, persist, or echo it except as a SHA-256.

Since V12 each alert is sent on every channel at once (`ContactDeliveryService`):
the SMS (`carlink.contact.provider`) and, when `carlink.whatsapp.provider` is
`meta` and the owner has not turned it off, WhatsApp through Meta's Cloud API
with an approved template (docs/whatsapp.md). Each channel's outcome is a row of
`conversation_deliveries`. The conversation's status is their aggregate:
DELIVERED when one channel reached the owner, SENT while one waits, FAILED only
when all failed. SMS reports are polled (TunisieSMS); WhatsApp reports arrive on
a signed webhook. The visitor no longer picks a channel.

Transactional e-mail goes through `SmtpEmailSender`; production points it at
Resend's SMTP relay (`smtp.resend.com:587`). Every message is built on
`EmailLayout` (English, inline `cid:` logo), see docs/deployment.md §2.

### Order pricing and promo codes
`OrderPricing` is the single place that prices an order: the subtotal of the
packs, the promo discount (percent of the eligible packs, rounded half-up to
2 decimals) and the fixed 7 TND delivery fee. The public
check (`PublicPromoCodeController`) and checkout (`OrderService.create`) both
use it, so the price the buyer sees is the price stored.

`PromoCodeService` is used two ways:

- `check(code, items)` is read-only: it returns the discount or a
  `PROMO_*` error for display.
- `redeem(code, items)` runs inside the order's transaction and claims one use
  with a conditional `UPDATE ... WHERE active AND valid_from <= now < valid_until
  AND (max_uses IS NULL OR used_count < max_uses)`. Zero rows updated means the
  code was taken or expired meanwhile, and the order is refused. If anything
  later fails, the rollback returns the use.

Only the `SINGLE` and `DOUBLE` packs are eligible (`OrderPricing.PROMO_PACKAGES`).
Validity dates are entered as days in `Africa/Tunis` and stored as instants,
with `valid_until` exclusive (the end of the last day).

### Security posture
- Stateless JWT (`SessionCreationPolicy.STATELESS`).
- BCrypt(12) password hashing.
- Refresh tokens stored **hashed** with rotation + revocation.
- Redis rate limiting on the public contact endpoint (per-IP and per-QR-token).
- The owner's phone is never disclosed to a visitor, a third party, or a log. It
  is used only to route the visitor's message to the owner, and is echoed back to
  the authenticated owner in their own profile so they can verify the relay
  number. Admin DTOs omit it. See `docs/security.md`.

## Data model (core relationships)

- `users 1—N vehicles`
- `vehicles 1—N qr_codes` (at most one ACTIVE per vehicle)
- `vehicles 1—N conversations`
- `conversations 1—N messages`
- `promo_codes 1—N orders` (`orders.promo_code_id`, set to null if a code row is ever removed;
  the order keeps the code text and `discount_amount`)
- `users 1—N refresh_tokens / password_reset_tokens / email_verification_tokens`

Schema is Flyway-only (`ddl-auto: validate`). `V1__init.sql` holds the base DDL
and `V2`–`V6` evolve it (timestamps, conversation status, read markers, the
orders/stickers tables, and the message `reason` column). Validation at startup
is what keeps entities in sync with the migrations.

## Deployment topology (production)

```
┌────────┐    HTTPS     ┌──────────────┐      ┌──────────┐
│ Phone/ │ ───────────► │ nginx/CDN    │ ───► │ backend  │ ──► PostgreSQL
│ owner  │              │ static+build │      │ (Spring) │ ──► Redis
└────────┘              └──────────────┘      └──────────┘ ──► Resend (SMTP)
                                                                  ──► TunisieSMS (SMS)
                                                                  ──► Meta (WhatsApp)
```

Running pieces:
- The backend serves the API and the public `/c/{token}` page.
- The frontend is a **React 19 + Vite** SPA served as static assets.
- Postgres + Redis are dedicated containers; MailHog is dev-only.
- Only the frontend's port is published in `docker-compose.prod.yml`. The
  backend binds to `127.0.0.1` because nginx reaches it over the internal
  network by service name.

Operational procedure (secrets, TLS, migrations, backup, rollback) lives in
`docs/deployment.md`; the security posture lives in `docs/security.md`.