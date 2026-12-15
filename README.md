<div align="center">

# CarLink

**Let people reach a vehicle's owner without ever seeing their phone number.**

يكلّموك، بلا ما يعرفو نومروك

[![CI](https://github.com/omarkdhai/CarLink/actions/workflows/ci.yml/badge.svg)](https://github.com/omarkdhai/CarLink/actions/workflows/ci.yml)
[![Security](https://github.com/omarkdhai/CarLink/actions/workflows/security.yml/badge.svg)](https://github.com/omarkdhai/CarLink/actions/workflows/security.yml)
[![Release](https://img.shields.io/github/v/tag/omarkdhai/CarLink?label=release&sort=semver)](https://github.com/omarkdhai/CarLink/tags)

[carlink.contact](https://carlink.contact)

</div>

---

## What it does

A CarLink sticker goes on the windshield. It carries a QR code that leads to a
contact page, not to a phone number.

1. **Someone scans the sticker** because the car blocks a gate, its lights are on,
   or there was a small accident.
2. **They pick a reason and write a short message** on a mobile page in Arabic,
   French or English. They never see who owns the car.
3. **The owner is alerted by SMS and WhatsApp** and answers from their dashboard.
   Their number stays private on both sides.

Owners buy stickers online (cash on delivery), activate them with the code in
the box, and renew yearly. An admin back office handles orders, printing,
reports, promo codes and moderation.

## Features

| For scanners | For owners | For the admin |
|---|---|---|
| Public contact page at `/c/{token}` | Account, vehicles, sticker activation | Dashboard with orders and revenue |
| Contact reasons + optional message | Alerts by SMS and WhatsApp | Order workflow and sticker printing |
| Arabic (default), French, English | Conversations dashboard | Promo codes (percent off, dates, usage limit) |
| Rate limiting and anti-spam | Yearly plan with renewal reminders | Reports and moderation |
| | Opt out of WhatsApp at any time | Audit log of every admin action |

**Ordering:** single sticker (29 TND), pack of 2 (49 TND) or business pack of
20 (450 TND), plus 7 TND delivery. Promo codes apply to the single and the pack
of 2, never to delivery.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 17, Spring Boot 4.2, Spring Security, Spring Data JPA |
| Database | PostgreSQL 15 with Flyway migrations (schema validated, never generated) |
| Cache and rate limits | Redis 7 |
| Frontend | React 19, TypeScript, Vite, Tailwind CSS 4, TanStack Query, i18next |
| Messaging | SMS (TunisieSMS or Telnyx), WhatsApp Cloud API (Meta), SMTP email (Resend) |
| QR codes | ZXing |
| Edge | Caddy (automatic HTTPS, HTTP/3) in front of nginx |
| Observability | Spring Actuator, Prometheus metrics and alert rules |
| Tests | JUnit 5, Mockito, Testcontainers, Vitest, Testing Library |
| CI/CD | GitHub Actions, images published to GitHub Container Registry |

## Architecture

A **modular monolith**. Each module has its own controller, service,
repository, DTOs and entities, and JPA entities never leave through the API.

```
Browser ──HTTPS──▶ Caddy ──▶ nginx (React SPA + /api proxy) ──▶ Spring Boot ──▶ PostgreSQL
                                                                     │
                                                                     ├──▶ Redis (rate limits)
                                                                     └──▶ SMS / WhatsApp / SMTP
```

| Module | Responsibility |
|---|---|
| `auth` | Registration, login, JWT access and refresh tokens, password reset |
| `user` | Owner profile and notification preferences |
| `vehicle` | Vehicles linked to an owner |
| `qr` | Secure tokens and the public `/c/{token}` page |
| `sticker` | Sticker issuance and owner activation |
| `order` | Guest cash-on-delivery orders and pricing |
| `promo` | Promo codes, checked and redeemed atomically at checkout |
| `renewal` | Yearly plan, grace period and reminder emails |
| `conversation` | Messages between scanners and owners |
| `notification` | Email, SMS and WhatsApp delivery behind provider interfaces |
| `contact` | Public "contact us" form |
| `admin` | Back office, statistics and audit log |
| `privacy` | Phone number encryption and data retention |
| `security` | JWT filters, rate limiting, anti-spam |
| `common` | Shared configuration, errors and DTOs |

More detail in [`docs/architecture.md`](docs/architecture.md).

## Privacy and security

- **Phone numbers stay private.** They are never placed in a QR code, URL, log
  or public response, and they are stored encrypted (AES-GCM).
- **QR codes hold only a random token** (`/c/{token}`). The database keeps its
  SHA-256 hash, not the token.
- **Passwords** are hashed with BCrypt and checked against known breaches
  (k-anonymity, the password never leaves the server).
- **Short-lived JWTs**; refresh tokens are hashed and revocable.
- **Rate limits** per IP and per QR token, backed by Redis.
- **Data retention:** old conversations, IP addresses and expired tokens are
  purged on a daily schedule.
- **Every change is scanned:** CodeQL, gitleaks, Trivy (dependencies and
  images) and `npm audit` run on each pull request.

The full model and its documented exceptions are in
[`docs/security.md`](docs/security.md).

## Getting started

### Requirements

- Docker with Docker Compose
- Node.js 22+ (for the secrets script and frontend development)
- Java 17 and Maven 3.9+ (only to run the backend outside Docker)

### Run the whole stack

```bash
node scripts/dev-secrets.mjs     # creates .env with strong random secrets (never printed)
docker-compose up -d --build
```

| Service | URL |
|---|---|
| Web app | http://localhost |
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Health | http://localhost:8080/actuator/health |

Every port is bound to `127.0.0.1`. The first admin signs in with
`ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` from `.env`.

By default email and SMS use **mock providers that only log** and WhatsApp is
off, so nothing is sent to real people during development. Set the providers in `.env`
(see `.env.example`) to send for real. MailHog is available with
`docker-compose --profile email up -d`.

### Develop the backend or frontend alone

```bash
docker-compose up -d postgres redis

cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev

cd frontend && npm install && npm run dev
```

## Testing

```bash
cd backend && mvn test           # unit + integration tests (Testcontainers needs Docker)
cd frontend && npm test          # Vitest
cd frontend && npm run lint
```

Integration tests extend `AbstractIntegrationTest`, which starts one shared
PostgreSQL and Redis for the whole run.

## Deployment

Production runs `docker-compose.prod.yml`: Caddy, nginx, the backend,
PostgreSQL and Redis on a single host. Only Caddy is published to the
internet.

**Releasing a version:**

1. Bump the version in `backend/pom.xml` and `frontend/package.json`.
2. Merge to `master` once CI is green.
3. Tag `vX.Y.Z`. The release workflow reruns CI and publishes both images to
   GitHub Container Registry.
4. On the server: back up, set `CARLINK_VERSION`, pull the images and restart.
   Flyway applies new migrations on startup.

Backups are encrypted and copied off-site every night, and an uptime monitor
watches the health endpoint. Secrets, TLS, migrations, rollback, backups and
restore are covered step by step in [`docs/deployment.md`](docs/deployment.md).

## Repository layout

```
backend/              Spring Boot application (modules under src/main/java/com/carlink)
frontend/             React application, nginx config and Dockerfile
caddy/                TLS edge configuration
monitoring/           Prometheus alert rules
scripts/              Dev and prod secret generators, backup script
docs/                 Architecture, security, deployment, WhatsApp, progress log
.github/workflows/    CI, security scans and release
docker-compose.yml        Local stack
docker-compose.prod.yml   Production stack
```

## Documentation

| Document | Contents |
|---|---|
| [`docs/architecture.md`](docs/architecture.md) | Modules, data model and request flows |
| [`docs/security.md`](docs/security.md) | Threat model, privacy rules and exceptions |
| [`docs/deployment.md`](docs/deployment.md) | Production runbook |
| [`docs/whatsapp.md`](docs/whatsapp.md) | WhatsApp Cloud API setup and templates |
| [`docs/progress.md`](docs/progress.md) | Development log |

## License

Proprietary. © 2026 CarLink. All rights reserved.
