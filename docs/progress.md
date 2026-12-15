# CarLink Development Progress

Status legend: ✅ done & verified · ⏳ in progress · ⬜ pending

> **Current state.** Phases 1–10 are the original build-out and are kept
> verbatim, including the test counts that were true at the time. Work done
> afterwards is recorded under [Stabilization work](#stabilization-work-after-phase-10).
>
> | | |
> |---|---|
> | Backend tests | **224 passing** (was 119 at Phase 10, 212 after Stabilization) |
> | Frontend tests | 21 passing — **not** covered by CI |
> | Migrations | `V1`–`V6` |
> | Contact relay | Telnyx SMS + static-audio alert call; WhatsApp intentionally disabled |
> | Docs | [`architecture.md`](architecture.md) · [`security.md`](security.md) · [`deployment.md`](deployment.md) |
>
> Run the suite: `TESTCONTAINERS_RYUK_DISABLED=true mvn verify` from `backend/`.

## Phase 1 — Foundation ✅

**Goal:** project scaffolding, Docker infra (Postgres/Redis/MailHog), Flyway, baseline configuration.

### Files created

| Path | Purpose |
|------|---------|
| `backend/pom.xml` | Spring Boot 3.2.5, Java 17, all deps (JPA, Security, Redis, Flyway, ZXing, JWT, MapStruct, Testcontainers) |
| `backend/src/main/java/com/carlink/CarLinkApplication.java` | Entry point; excludes `UserDetailsServiceAutoConfiguration` |
| `backend/src/main/java/com/carlink/common/config/CarLinkProperties.java` | `carlink.*` config binding (jwt, qr, ratelimit, conversation, contact, security) |
| `backend/src/main/java/com/carlink/common/config/AppConfig.java` | Forwarded-header filter, config props registration |
| `backend/src/main/java/com/carlink/common/entity/BaseEntity.java` | `createdAt`/`updatedAt` auditing |
| `backend/src/main/java/com/carlink/common/exception/*` | `ApiException` hierarchy + `GlobalExceptionHandler` |
| `backend/src/main/java/com/carlink/common/dto/ApiError.java` | Standard error payload |
| `backend/src/main/java/com/carlink/security/config/SecurityConfig.java` | Stateless, CORS; **placeholder permit-all** (Phase 2 adds JWT) |
| `backend/src/main/resources/application.yml` (+ `-dev`, `-prod` profiles) | Configuration |
| `backend/src/main/resources/db/migration/V1__init.sql` | Full schema: users, vehicles, qr_codes, conversations, messages, refresh_tokens, password_reset_tokens, email_verification_tokens, reports, audit_logs |
| `docker-compose.yml` | postgres:15-alpine, redis:7-alpine, mailhog (behind `email` profile) |
| `.env.example`, `.gitignore`, `.dockerignore` | Environment + hygiene |
| `docs/architecture.md`, `docs/security.md` | Architecture & security model |
| `README.md`, `CLAUDE.md` | Docs / env notes |

### Verification results

- `mvn clean package` ✅ BUILD SUCCESS (test green).
- `ContextSmokeTest` (Testcontainers postgres:15-alpine + redis:7-alpine) ✅ passed — Flyway V1 applied, schema validated.
- Live stack (`docker compose up -d`) — postgres + redis healthy.
- Packaged jar boot (`--spring.profiles.active=dev`):
  - Health `{"status":"UP","groups":["liveness","readiness"]}`
  - Flyway validated, schema up to date (11 tables present)
  - Custom stateless security chain active (confirmed no CSRF / no form-login)
  - Redis `PONG` confirmed

### Notes / constraints discovered

- Docker Hub unreachable ⟹ (a) Ryuk disabled for tests, (b) `postgres:15-alpine`/`redis:7-alpine` used instead of `16-alpine`, (c) MailHog needs `docker compose --profile email up`.
- `flyway-database-postgresql` module **removed** — Spring Boot 3.2.5 pins Flyway 9.22.3 where Postgres support is in `flyway-core`. Adding it with no managed version would break the build.
- `org.testcontainers:redis` **does not exist** on Maven Central (only `com.redis:testcontainers-redis`); Redis containers use `GenericContainer`.

## Phase 2 — Authentication + JWT ✅

**Goal:** full auth flow — register, email verification, login with throttling, JWT access tokens, hashed + rotated refresh tokens, logout revocation, password reset, and an owner profile endpoint that never leaks the private phone.

### Files created

| Path | Purpose |
|------|---------|
| `common/security/TokenGenerator.java` | Secure-random opaque tokens + SHA-256 hashing |
| `auth/model/RefreshToken.java`, `AbstractOneTimeToken.java`, `PasswordResetToken.java`, `EmailVerificationToken.java` | Token entities (raw value never stored) |
| `auth/repository/*` | Token repositories |
| `auth/service/JwtService.java` | Issue/parse short-lived access tokens |
| `auth/service/AuthService.java` | register → verify → login → refresh (rotation) → logout (revocation) → password reset |
| `auth/service/CustomUserDetailsService.java`, `LoginAttemptService.java` | Principal loading; Redis-backed brute-force lockout (5 failures / 15 min) |
| `auth/controller/AuthController.java` | `/api/v1/auth/**` endpoints |
| `security/filter/JwtAuthenticationFilter.java` | Bearer-token validation, sets `UserPrincipal` |
| `security/config/SecurityConfig.java` | Stateless chain; route rules; 401/403 JSON errors |
| `user/*` | `UserResponse` (no phone), `UserController` (`/me` GET+PATCH), `UserService` |
| `notification/email/*` | `EmailSender` abstraction + `mock` (logs) / `smtp` adapters |
| Tests | `AuthFlowIntegrationTest` (4), `AuthServiceTest` (17), `JwtServiceTest` (3), `TokenGeneratorTest` (4) |

### Security properties verified

- Access token: JWT, 15 min. Refresh token: opaque, SHA-256 hashed at rest, 7 days.
- Refresh rotates the token and revokes the old one; reuse of a revoked token revokes the whole family.
- Login throttled after 5 failures (even the correct password is rejected while locked).
- Password reset invalidates all sessions; email/password-reset tokens are single-use.
- `/users/me` returns profile **without** `phone` — phone is accepted on register/profile edit but never serialized.

### Verification results

- Full suite: **29 tests green** (`mvn package`), incl. 4 live Testcontainers integration tests.
- Live `curl` of the running jar against the Docker Compose stack confirmed register → verify → login → `/me` (no phone) → refresh rotation → old-token rejection → logout revocation → password reset.

## Phase 3 — Vehicles ✅

**Goal:** owner-scoped vehicle CRUD with strict ownership validation — no user can read, modify, or delete another user's vehicle, and every response is phone-free.

### Files created

| Path | Purpose |
|------|---------|
| `vehicle/model/Vehicle.java`, `VehicleStatus.java` | Vehicle entity (ACTIVE / ARCHIVED) |
| `vehicle/repository/VehicleRepository.java` | Persistence, owner+status scoped queries |
| `vehicle/dto/CreateVehicleRequest.java`, `UpdateVehicleRequest.java`, `VehicleResponse.java` | Request/response DTOs (no owner data in responses) |
| `vehicle/service/VehicleService.java` | CRUD + ownership checks; soft 50-vehicle cap; unknown-status → 400 |
| `vehicle/controller/VehicleController.java` | `/api/v1/vehicles/**` |
| Tests | `VehicleServiceTest` (15), `VehicleFlowIntegrationTest` (3) |

### Design decisions

- **Ownership by 404, not 403:** a vehicle not owned by the caller resolves to "not found", so a cross-owner probe leaks nothing about whether a vehicle exists.
- **Default list = active fleet:** `GET /vehicles` returns ACTIVE vehicles only; archived ones are shown via `?status=ARCHIVED`. Archiving keeps history and removes the vehicle from the active list.
- **PATCH semantics:** only provided fields are updated; an empty license plate is rejected.
- **Validation:** a soft cap of 50 vehicles/owner returns 400; unknown status filter returns 400.

### Verification results

- Full suite: **47 tests green** (15 vehicle unit + 3 vehicle integration, no regressions to the 29 prior).
- Live `curl`: create → list → get → PATCH → archive → filtered list → delete; cross-owner get/delete → 404; missing plate → 400; bad status → 400; unauthenticated → 401; no phone field anywhere.

### Test-infrastructure fix (important)

Integration test classes now share a **single long-lived Testcontainers instance** (static holder in `AbstractIntegrationTest`) instead of per-class `@Container`. With Spring's cached `ApplicationContext`, the second integration class previously reused a context pointing at the first class's already-stopped database. Sharing containers keeps every cached context valid for the whole JVM.

## Phase 4 — Secure QR generation ✅

**Goal:** secure QR codes with a full token lifecycle. The QR encodes only the public page URL; the raw token is shown once and only its SHA-256 is stored; regenerating burns the previous QR (one ACTIVE per vehicle, DB-enforced).

### Files created

| Path | Purpose |
|------|---------|
| `qr/model/QrCode.java` | Entity → `qr_codes`; stores only `tokenHash`; `deactivate()` |
| `qr/repository/QrCodeRepository.java` | Active-by-vehicle lookups |
| `qr/dto/QrIssuedResponse.java` | Raw token + public URL + PNG data URI (returned **once**) |
| `qr/dto/QrStatusResponse.java` | Status/history payload — **no token ever** |
| `qr/service/QrImageGenerator.java` | ZXing PNG rendering as base64 data URI; UTF-8, M error correction |
| `qr/service/QrService.java` | Issue/regenerate/current/history/deactivate, ownership-scoped |
| `qr/controller/QrController.java` | `POST /vehicles/{id}/qr`, `GET .../qr`, `GET .../qr/history`, `POST .../qr/deactivate` |
| `db/migration/V2__add_updated_at_to_qr_codes.sql` | `qr_codes` gains `updated_at` to match `BaseEntity` (validate mode) |
| Tests | `QrServiceTest` (9), `QrFlowIntegrationTest` (3) |

### Design decisions

- **Token shown exactly once.** Generation returns the raw token, its public URL, and the image; every later read (`GET`, history) returns only record status — no token field exists.
- **Only `SHA-256(token)` at rest.** Verified live: DB rows hold 64-char hashes only.
- **One ACTIVE QR per vehicle**, guaranteed two ways: service deactivates the previous one on regenerate, and a partial unique index rejects any transient second-active row. A Hibernate flush is issued after the deactivation so the index never sees two active rows.
- **Ownership by 404** (same as vehicles): cross-owner QR access resolves to not-found.
- **QR payload is pure navigation** — `{publicUrl}/c/{token}`. Integration test decodes the PNG with ZXing and asserts the text equals the URL and contains no owner/vehicle info.
- **`V2` migration** added `updated_at` to `qr_codes` (V1 created it without the column while every other table maps `BaseEntity`).

### Verification results

- Full suite: **59 tests green** (9 QR unit + 3 QR integration, no regressions from 47).
- Live `curl` + `psql`: generate → status (no token leak) → regenerate (old burned, history=2) → deactivate (status 404) → cross-owner generate → 404; DB holds only hashes.

## Phase 5 — Public QR contact page ✅

**Goal:** the page a scanned QR opens. Mobile-first HTML at `/c/{token}`, a safe public JSON view, and an unauthenticated contact submission that persists a conversation + message — all rate-limited, never exposing a phone number, license plate, or the raw token itself.

### Files created

| Path | Purpose |
|------|---------|
| `common/exception/TooManyRequestsException.java` | 429 exception carrying `retryAfterSeconds` |
| `common/exception/GlobalExceptionHandler.java` | +429 handler with `Retry-After` header |
| `conversation/model/Channel.java`, `ConversationStatus.java`, `Conversation.java`, `Message.java` | Conversation + message entities (`createdAt` set manually, no `updated_at`) |
| `conversation/repository/ConversationRepository.java`, `MessageRepository.java` | Persistence |
| `conversation/service/ConversationService.java` | `open(...)` with expiry from `carlink.conversation.expiry-hours`, `appendMessage(...)` |
| `qr/dto/QrPublicView.java`, `VehicleSafe` | Safe public vehicle summary (nickname/brand/model/color) — **no phone, no plate** |
| `qr/dto/ContactSubmitRequest.java`, `ContactSubmitResponse.java` | Channel + message (≤500 chars); generic success |
| `qr/service/PublicQrService.java` | resolve + submit, both rate-limited **before** the SHA-256 token lookup; inner `RateLimits` record with hashed keys |
| `qr/controller/PublicContactController.java` | `GET /api/v1/public/qr/{token}`, `POST /api/v1/public/qr/{token}/contact` (unauthenticated) |
| `qr/controller/PublicPageController.java` | `GET /c/{token}` → mobile-first HTML; token derived from `location.pathname`, **never embedded** |
| `security/config/SecurityConfig.java` | +`/c/**`, `/api/v1/public/**` permitAll |
| Tests | `PublicQrServiceTest` (10), `PublicContactFlowIntegrationTest` (5) |

### Design decisions

- **The page opens end-to-end public, the data stays private.** `QrPublicView` simply has no phone/plate fields — nothing can leak them. The HTML renders a vehicle label assembled from nickname+brand/model/color and HTML-escapes it (a hostile nickname cannot inject markup).
- **Raw token never re-embedded.** The served HTML derives the token from `decodeURIComponent(location.pathname…)`; the substring of the URL someone already scanned is all it needs, so the server never echoes the token into the page body.
- **Hash-only lookup, hashed rate-limit keys.** `PublicQrService` resolves via `findByTokenHash(sha256(rawToken))`; IP and per-QR limiter keys are themselves SHA-256-hashed (`public-ip:<sha256(ip)>` / `public-qr:<sha256(token)>`) so Redis never holds a raw IP or raw token.
- **Rate limit first, existence check second.** Both resolve and submit call `requireRate(...)` before the QR lookup, so probing an unknown token is throttled just like a valid one (unknown token after a warm window → 404; during the window → 429 + `Retry-After`).
- **Generic success.** Submission replies `{conversationId, "Message sent to the owner."}` — no visitor-identifying echo at all.
- **Conversation expiry.** Each submission opens a conversation expiring `carlink.conversation.expiry-hours` later (default hours), ready for Phase 7's owner dashboard.

### Verification results

- Full suite: **73 tests green** (10 public unit + 5 public integration, no regressions from 59).
- Live `curl` + `psql` against the dev jar + compose stack: register → vehicle → QR `publicUrl` = `http://localhost:8080/c/{token}` → page 200 with form/WhatsApp/SMS/vehicle label and **0 occurrences** of the raw token, plate, or phone → JSON view returns only safe fields → contact POST persists `conversations` (WHATSAPP/SENT) + `messages` rows → unknown-token page 404 and API 429+`Retry-After` → `qr_codes` stores 64-char `token_hash` only.

### Test-infrastructure lesson

Integration test classes share one Postgres container, so email registration must be unique per class **and** per run: each class uses a distinct prefix (`pc`/`qr`/`owner`/`auth`) over a monotonic static counter. A per-test reset of that counter (as in an early draft of `PublicContactFlowIntegrationTest`) re-registers `pc1@example.com` in every test and collides with the DB the previous test populated.

## Phase 6 — WhatsApp + SMS delivery ✅

**Goal:** actually deliver a visitor's contact request to the vehicle owner over the chosen channel. Phase 5 only persisted a `conversation` + `message` and optimistically stamped `SENT`; Phase 6 introduces a channel-sender abstraction (mirroring the `EmailSender` pattern) so a submission is now relayed and the conversation records the real outcome (`SENT` / `FAILED`). Owner phone stays server-side — it is passed to the relay internally and never logged, serialized, or echoed.

### Files created / changed

| Path | Purpose |
|------|---------|
| `conversation/model/ConversationStatus.java` | +`PENDING` (awaiting relay) |
| `db/migration/V3__allow_pending_conversation_status.sql` | widen `conversations.status` CHECK to admit `PENDING` |
| `conversation/service/ConversationService.java` | +`updateStatus(id, status)` |
| `notification/contact/ContactDelivery.java` | internal record `(channel, ownerPhone, message)` — never a DTO |
| `notification/contact/ContactChannelSender.java` | `boolean send(ContactDelivery)` — the delivery seam |
| `notification/contact/LogContactChannelSender.java` | dev mock for both channels; logs `[CONTACT-DEV]` with the **SHA-256 of the phone**, never the raw number |
| `notification/contact/ContactDeliveryService.java` | orchestrates one send; records SENT/FAILED; swallows relay errors so a failed send doesn't roll back the persisted request |
| `qr/service/PublicQrService.java` | `submit` now opens with `PENDING`, then `contactDeliveryService.deliver(...)` (owner phone from the vehicle's owner) |
| Tests | `ContactDeliveryServiceTest` (3), `LogContactChannelSenderTest` (2); `PublicQrServiceTest` + `PublicContactFlowIntegrationTest` updated |

### Design decisions

- **Abstraction + mock, selectable by config.** The active sender is chosen by `carlink.contact.provider` (default `mock`) exactly like `carlink.email.provider` — a real WhatsApp/Twilio sender can be added behind `ContactChannelSender` without touching the flow (Phase 10).
- **Phone redaction is enforced by a test.** `LogContactChannelSenderTest` captures the sender's log and asserts the raw phone never appears (only its SHA-256). Whole-log live check also showed 0 occurrences of the raw phone.
- **`PENDING` → `SENT`/`FAILED`.** A conversation is created `PENDING` before the relay runs; `ContactDeliveryService` flips it to `SENT` (accepted) or `FAILED` (rejected/exception). `FAILED` is now set for real (it was enum-only before).
- **Delivery failures are swallowed, never propagate.** A relay exception records `FAILED` and returns — the persisted request survives, and the visitor still gets the generic success response (the owner sees the failure in the Phase 7 dashboard).

### Verification results

- Full suite: **78 tests green** (5 new, no regressions from 73).
- Live `curl` + `psql` + log: register → vehicle → QR → `POST .../contact` (SMS) → `conversations.status = SENT`; app log shows `[CONTACT-DEV] channel=SMS | owner=<sha256> | message=…`; `grep` of the raw phone across the whole log returned 0.

## Phase 7 — Conversations & owner dashboard ✅

**Goal:** give the vehicle owner a private dashboard of their conversations — list across all vehicles (or filtered per vehicle), drill into full message history, mark conversations as read, and an automated sweeper that flips stale conversations to `EXPIRED`.

### Files created / changed

| Path | Purpose |
|------|---------|
| `db/migration/V4__add_read_at_to_conversations.sql` | `conversations.read_at` column + `(vehicle_id, read_at)` index |
| `conversation/model/Conversation.java` | +`readAt` (`Null` = unread) |
| `conversation/repository/ConversationRepository.java` | owner- and vehicle-scoped list queries; `findByExpiresAtBeforeAndStatusIn` for the sweeper |
| `conversation/repository/MessageRepository.java` | `findAllByConversation_IdOrderByCreatedAtAsc` |
| `conversation/dto/ConversationSummaryResponse.java` | dashboard list item (unread flag, 80-char last-message preview) |
| `conversation/dto/ConversationMessageResponse.java` | one chat message (named to avoid colliding with `common.dto.MessageResponse`) |
| `conversation/dto/ConversationDetailResponse.java` | summary fields + full `messages[]` history |
| `conversation/service/ConversationService.java` | +`listForOwner`, `listForVehicle`, `getForOwner`, `markRead`, `sweepExpiredConversations` (`@Scheduled`) |
| `conversation/controller/ConversationController.java` | `GET /api/v1/conversations[?vehicleId=]`, `GET /{id}`, `POST /{id}/read` |
| `vehicle/service/VehicleService.java` | `getOwned(...)` made `public` so conversation ownership reuses the same 404-scoping primitive |
| `application.yml` | +`carlink.conversation.sweep-interval-ms` (default 1 h) |
| `scripts/verify-phase7.sh` | repeatable live-verification flow |
| Tests | `ConversationServiceTest` (12), `ConversationControllerTest` (5), `ConversationFlowIntegrationTest` (8) |

### Design decisions

- **Ownership by 404, same as vehicles.** The dashboard loads only conversations whose vehicle the caller owns; a cross-owner read or mark-read resolves to not-found, so existence is never revealed.
- **`read_at` = the read marker; `Null` means unread.** No separate unread counter column to drift — the list computes `unread` from `readAt == null`.
- **List is lightweight; detail is the only full-content view.** The dashboard list truncates the last message to 80 chars; the full visitor text appears only in the authenticated, ownership-scoped detail view. This is the one deliberate exception to "message content never returned by APIs" (CLAUDE.md updated to state it) — content stays off every public/unauthenticated surface.
- **Expiry sweeper is config-driven and idempotent.** `@Scheduled` (fixed delay from `sweep-interval-ms`) finds `PENDING`/`SENT` conversations past `expiresAt` and flips them to `EXPIRED`; running it on already-expired/final rows is a no-op.
- **Message DTO renamed.** `conversation/dto/MessageResponse` would have shadowed the pre-existing `common/dto/MessageResponse` used for action acknowledgments — renamed to `ConversationMessageResponse`.

### Verification results

- Full suite: **103 tests green** (25 new — 12 service + 5 controller + 8 integration, incl. the two Unit runs covering the sweeper against real Postgres; no regressions from 78).
- Live `curl` + `psql` against the dev jar + compose: two owners → vehicle + QR → two visitor contacts (WHATSAPP, SMS) → owner dashboard lists both newest-first, both unread, previews correct → detail returns history in order with **no licensePlate/phone leak** → mark-read flips `unread` to `false` (other conversation untouched) → cross-owner GET/mark-read `404`, unauthenticated `401`, other owner's dashboard empty → DB shows `read_at` populated and `qr_codes` holding hashes only; raw phone appears **0 times** in the app log.

### Test-hygiene fix along the way

`PublicContactFlowIntegrationTest` asserted **global** `messageRepository.findAll()` counts — correct only while it was the sole class writing messages to the shared Testcontainers DB. Scoped those assertions to the test's own conversation (and a before/after count) so the suite stays correct now that the conversation dashboard tests add more rows.

## Phase 8 — Admin + reports ✅

**Goal:** anonymous visitor report filing (rate-limited, public), admin moderation queue with CSV export, user management with self/last-admin guards, audit trail, and analytics overview.

### Files created / changed

| Path | Purpose |
|------|---------|
| `admin/model/Report.java`, `ReportReason.java`, `ReportStatus.java` | Report entity + enums |
| `admin/model/AuditLog.java` | Audit entity (jsonb details) |
| `admin/repository/ReportRepository.java`, `AuditLogRepository.java` | Persistence + `@EntityGraph` for lazy-safe CSV |
| `admin/dto/AdminActor.java`, `AdminUserResponse.java`, `ReportSummaryResponse.java`, `ReportDetailResponse.java`, `AdminStatsResponse.java`, `AuditLogResponse.java` | DTOs (no phone) |
| `admin/dto/ChangeRoleRequest.java`, `ReportStatusRequest.java` | Mutation requests |
| `admin/service/ReportService.java` | file/list/get/changeStatus |
| `admin/service/AdminUserService.java` | list/search/get/activate/deactivate/changeRole |
| `admin/service/AdminStatsService.java` | overview counts |
| `admin/service/AuditLogService.java` | atomic audit in REQUIRES_NEW |
| `admin/service/ReportCsvExporter.java` | hand-rolled CSV export |
| `admin/controller/AdminUserController.java` | `/api/v1/admin/users` CRUD |
| `admin/controller/AdminReportController.java` | `/api/v1/admin/reports` + export |
| `admin/controller/AdminStatsController.java` | `/api/v1/admin/stats` |
| `admin/controller/AdminAuditLogController.java` | `/api/v1/admin/audit-logs` |
| `qr/dto/ReportSubmitRequest.java`, `qr/controller/PublicReportController.java` | public report endpoint |
| `admin/config/AdminBootstrapRunner.java` | dev-only admin bootstrap |
| `user/repository/UserRepository.java` | +`search(q,active,role)` with `cast(:q as text)` for PostgreSQL |
| `auth/service/AuthService.java` | +active check on refresh |
| `application.yml` | +`carlink.admin`, `carlink.ratelimit.report-ip-per-minute` |
| Tests | `ReportServiceTest` (10), `AdminUserServiceTest` (9), `AdminStatsServiceTest` (2), `AuditLogServiceTest` (3), `AdminReportControllerTest` (3), `AdminUserControllerTest` (3), `AdminStatsControllerTest` (2), `AdminAuditLogControllerTest` (2), `PublicReportControllerTest` (3), `PublicReportFlowIntegrationTest` (3), `AdminFlowIntegrationTest` (8) |

### Design decisions

- **Report filed by visitor against a conversation.** Conversation must exist → 404 if not. Reporter IP captured for moderation only (never exposed via API).
- **Admin message-content exception.** `ReportDetailResponse.conversation.lastMessageContent` exposes the reported message body — the second deliberate exception (after Phase 7's owner dashboard). Requires JWT + ROLE_ADMIN.
- **CSV export is lazy-safe.** `@EntityGraph(attributePaths = {"conversation", "conversation.vehicle"})` fetches all in one query; detached rows render safely in `toCsv()`.
- **Null conversation after deletion.** `conversation_id` has `ON DELETE SET NULL`; report survives. DTO uses `@JsonInclude(ALWAYS)` to serialize explicit `null`.
- **Self/last-admin guards.** Cannot deactivate/demote self; cannot demote the last admin (`countByRole(ADMIN) <= 1`).
- **Audit is atomic.** `AuditLogService.record()` runs in `REQUIRES_NEW` so a failing audit never rolls back the primary action. Swallows exceptions with a warning.
- **Rate-limited public report.** Per-IP limit before any DB write; key = SHA-256 hash of IP.
- **PostgreSQL LIKE type inference.** `UserRepository.search` uses `cast(:q as text)` to avoid `lower(bytea)` on untyped parameters.

### Verification results

- Full suite: **119 tests green** (26 new — service/controller/integration, no regressions from 103).
- Live: bootstrap admin → register owner → vehicle → QR → contact → anonymous report → admin list/detail/status → CSV export → user deactivate/activate → role change with audit trail.

### Bug fixes during integration tests

1. **Mockito matchers in verify()** — mixed raw args with matchers caused `InvalidUseOfMatchersException`. Fixed with `eq()` wrapper.
2. **E.164 phone validation** — test phones like `+21655{seq}` too short (need 7+ digits after `+`). Fixed to `+21655100{seq}`.
3. **PostgreSQL bytea type** — `lower(:q)` failed without `cast(:q as text)`. Fixed in `UserRepository.search`.
4. **Lazy loading in CSV** — detached entities caused `LazyInitializationException`. Fixed with `@EntityGraph`.
5. **JSON null omission** — global `non_null` dropped `conversation: null`. Fixed with `@JsonInclude(ALWAYS)`.
6. **CSV header mismatch** — missing `details` column. Fixed header and body.

## Phase 9 — Security hardening + tests ✅

**Goal:** Add security HTTP headers to protect against common web vulnerabilities.

### Changes

| Path | Purpose |
|------|---------|
| `security/config/SecurityConfig.java` | Added security headers: HSTS, CSP, X-Frame-Options, X-Content-Type-Options, Referrer-Policy |

### Security headers added

1. **HSTS** (`Strict-Transport-Security`): `includeSubDomains`, `maxAge=1 year`
2. **CSP** (`Content-Security-Policy`): restrictive default, allows self + swagger/CDN
3. **X-Frame-Options**: `DENY` — prevents clickjacking
4. **X-Content-Type-Options**: `nosniff` — prevents MIME sniffing
5. **Referrer-Policy**: `strict-origin-when-cross-origin`
6. **Cache control**: disabled for sensitive endpoints

### Verification results

- Full suite: **119 tests green** (no regressions).

## Phase 10 — Production + CI/CD ✅

**Goal:** ship the backend as a hardened production Docker image and deploy it alongside Postgres + Redis with a single compose stack.

### Files created / changed

| Path | Purpose |
|------|---------|
| `backend/Dockerfile` | Multi-stage image: Maven build → JRE runtime as non-root user |
| `docker-compose.prod.yml` | Production stack: app + Postgres + Redis with healthchecks and named volumes |
| `.github/workflows/ci.yml` | GitHub Actions: `mvn verify` (Testcontainers) + Docker image build |
| `.env.example` | + prod vars (MAIL_*, APP_PORT) and + `RATE_LIMIT_REPORT_IP_PER_MINUTE` (was missing from the Phase 8 docs) |
| `README.md` | Production deployment section, updated status of Phases 2–9 |

### Design decisions

- **Multi-stage build** — `maven:3.9-eclipse-temurin-17` compiles (deps cached via `dependency:go-offline`); the runtime stage is only `eclipse-temurin:17-jre`, keeping the image small and free of build tooling.
- **Non-root runtime** — dedicated `carlink` user; no shell, no build tools in the final image.
- **Compose fails fast** — `${VAR:?}` interpolation stops the stack if any required secret (`POSTGRES_PASSWORD`, `REDIS_PASSWORD`, `JWT_SECRET`, `JWT_REFRESH_SECRET`, `MAIL_HOST`, `MAIL_USERNAME`, `MAIL_PASSWORD`) is missing.
- **Healthcheck-gated start** — the app `depends_on` Postgres (`pg_isready`) and Redis (`redis-cli ping`); its own healthcheck curls `/actuator/health`.
- **`curl` installed in runtime** (Ubuntu-based temurin JRE ships neither curl nor wget by default) to power the healthcheck.

### Verification results

- `docker compose -f docker-compose.prod.yml config` → passes with dummy env; correctly errors (`:?`) without the required secrets.
- CI workflow (`ci.yml`) added on top: `mvn -B -ntp verify` on ubuntu-latest (Testcontainers pulls `postgres:15-alpine`/`redis:7-alpine` from Docker Hub, which works on hosted runners — no Ryuk disable needed), surefire reports uploaded as a build artifact, then a `docker-build` job compiles the multi-stage Dockerfile via Buildx with GHA layer caching.
- Image build not run here — Docker Hub is unreachable in this dev environment; the build stage uses public images on a normal CI host.
- Full suite (119 tests) unaffected — no Java changes in this phase.

## Phase 11 — CI/CD pipeline ⏳ (CI only)

**Status:** effectively delivered inside Phase 10, which created
`.github/workflows/ci.yml`. There is no deployment automation — this is CI, not
CD. Documented here because Phase 10 left it as an open box.

### What actually runs

| Job | Does |
|-----|------|
| `test` | `mvn -B -ntp verify` on `ubuntu-latest`, Java 17 (Temurin) with the Maven cache. Testcontainers provides real Postgres + Redis; surefire reports upload as an artifact (14-day retention). |
| `docker-build` | `needs: test`. Buildx builds `backend/Dockerfile`, `push: false`, tagged `carlink:ci-${{ github.sha }}`, with GitHub Actions layer caching (`mode=max`). |

### Triggers and gaps

- Runs on PRs and on pushes to `master`. A branch push alone does **not** trigger
  it — a PR must be open.
- **The frontend is not built, linted, or tested in CI.** All 21 frontend tests
  and the lint pass are local-only. This is the most significant gap here.
- The image is built but never pushed, so there is no registry artifact and
  nothing for a deploy stage to consume.
- No dependency scanning, no SAST, no CodeQL, no coverage gate.
- Buildx warns that no output is specified; harmless for a build-only job, but
  it will need addressing when `push: true` is introduced.

### Docker build reliability fix

Commit: `9f608da`, replacing the ineffective retry loop added in `9546c1d`.

The `docker-build` job failed on GitHub runners with a non-resolvable parent POM
(`spring-boot-starter-parent:3.2.5`) that demonstrably exists on Maven Central.
Cause: Maven caches failed resolutions as `*.lastUpdated` markers inside the
build layer, and `dependency:go-offline` does not retry around them — so the
original retry loop replayed the same cached failure. Fixed by adding `-U`,
deleting the markers before each attempt, retrying five times with backoff,
pinning `-Dmaven.repo.local`, and dropping `set -e` so the final sleep could not
abort the build. Confirmed green on CI.

## Stabilization work (after Phase 10)

A follow-up audit of the delivered system against its own docs found several
claims that did not match the code. These phases fixed the code and then the
docs. Full deployment procedure is now in [`deployment.md`](deployment.md).

### Phase A — Compose and container bring-up

Commits: `496f164` (frontend image), `9546c1d` (backend image), `fb7e5b3` (wiring).

- The dev and prod compose files did not actually run the application. `fb7e5b3`
  added container names, a network, healthchecks, and healthcheck-gated
  `depends_on` so the backend starts after Postgres and Redis are genuinely
  accepting connections.
- Added `frontend/Dockerfile` and `nginx.conf` so the SPA is served by a real
  image rather than only via `npm run dev`.
- The backend image runs as a dedicated non-root user (uid 999) with a writable
  `/tmp`; the earlier layer failed to start as an arbitrary uid.
- Verified the app boots, Flyway migrates, and `/actuator/health` reports UP.

### Phase B — Configuration and security correctness

Commits: `15c6e8c`, `4b39c68`, `8c42630`.

- **Real bug:** `GET /c/{token}` returned HTTP 500 because the controller
  required a `reason` it never supplied. Fixed, with
  `PublicPageControllerTest` added as a drift guard.
- **Security regression:** `SecurityConfig` had disabled `X-Content-Type-Options`
  and `Cache-Control`. `nosniff` was restored; `Cache-Control` is now applied
  selectively to sensitive endpoints. A 500 on `/c/{token}` was the symptom that
  surfaced it.
- HSTS is now gated on `carlink.security.hsts-enabled` (on in `prod`) instead of
  being applied unconditionally in every environment.
- `ForwardedHeaderFilter` is `@Profile("prod")` — honouring `X-Forwarded-*` in
  dev let any client forge its own IP and evade the Redis rate limiter.
- nginx overwrites `X-Forwarded-For` rather than appending, so a client-supplied
  value cannot ride along.
- Springdoc is disabled in `prod`; `/v3/api-docs` and `/swagger-ui/**` are
  `permitAll`, so this needed a behavioural test to confirm. See
  `SwaggerDisabledTest` and its `SwaggerEnabledTest` control.
- Stale Angular `:4200` defaults (a leftover from before the React rewrite)
  replaced with the Vite dev port; CORS origins and mail variables are now bound
  to `carlink.*` properties instead of being hardcoded.
- Added the Prometheus registry and explicit `management.endpoints.web.exposure`
  rather than the `*` wildcard.

### Phase C — Production operations

Commit: `dabcb72`.

- **Readiness was reporting UP with the database and Redis both down.** Spring's
  readiness group contains only `readinessState` by default. It now names `db`
  and `redis`. Liveness deliberately still excludes dependencies, so a database
  blip does not trigger a restart loop; a test asserts that.
- The backend port is now bound to `127.0.0.1` in `docker-compose.prod.yml`.
  nginx reaches it internally by service name, so publishing it to `0.0.0.0` was
  a second, unfiltered path to the API and `/actuator`.
- Added `stop_grace_period: 30s` so redeploys do not sever an in-flight scan, and
  capped container logs (Docker's `json-file` default is unbounded).
- Wrote `docs/deployment.md` and reconciled `architecture.md` and `security.md`
  with the code.

### Phase E — Telnyx contact relay

- **Real delivery behind `carlink.contact.provider`.** `mock` (default) keeps the
  logging senders; `telnyx` activates `TelnyxContactChannelSender` (SMS via the
  Telnyx Messages API) and `TelnyxAnonymousCallSender` (alert call with a static
  `TELNYX_VOICE_AUDIO_URL` clip). A single `TelnyxClient` bean is built only when
  the provider is `telnyx` and fails fast if `TELNYX_API_KEY` is blank.
- **WhatsApp removed from the product surface.** Telnyx only permits free-text
  WhatsApp inside a 24-hour window the owner opens first, which an unprompted QR
  scan never does. `carlink.contact.enabled-channels` defaults to `SMS`; the
  public page renders exactly those channels and the submit endpoint returns 400
  for anything else (so the page cannot offer a channel the API refuses).
- **`AnonymousCallService` replaced** by the `AnonymousCallSender` interface with
  a logging and a Telnyx implementation, matching the sender-abstraction pattern.
- **Delivery correctness.** A missing/blank owner phone now fails the conversation
  instead of sending to `null`, and a failed alert call no longer downgrades a
  message that was already delivered (verified by tests).
- Body text is kept ASCII-only to stay in GSM-7, and reuses `ContactReason.label()`
  rather than duplicating the label switch. New unit tests mock the Telnyx SDK
  (`TelnyxContactChannelSenderTest`, `TelnyxAnonymousCallSenderTest`).

### Phase F — order confirmation email

- **Buyers are emailed when their order is placed.** A new
  `OrderConfirmationEmailComposer` renders a branded HTML email (blue header,
  green check, "Your order is confirmed!", the `CL-XXXXXXXX` reference, item and
  total breakdown, delivery details, and a "Need help? Reply to this email."
  footer) plus a plain-text alternative for clients that cannot render HTML.
- **Sent after commit, failure-safe.** The send is registered as a
  `TransactionSynchronization.afterCommit` hook, so a rolled-back checkout can
  never email a confirmation, and a delivery failure only logs a warning — the
  order is never lost because SMTP is down.
- **No token leakage.** Raw QR/sticker tokens are deliberately absent: they are
  returned exactly once by the checkout response. Customer-supplied values are
  HTML-escaped, and the mock dev sender logs only the subject and body length.
- **`EmailSender` grew a `sendHtml` method**; `SmtpEmailSender` now sets a
  configurable envelope sender and Reply-To (`carlink.email.from` /
  `reply-to`), needed because Gmail rejects a sender the authenticated account
  does not own. `MAIL_SMTP_AUTH` / `MAIL_SMTP_STARTTLS` are now configurable so
  the same code speaks implicit-TLS port 465 (Gmail) and STARTTLS port 587.
- **Verified end to end**: placed a live order against the dev backend and the
  message was accepted by `smtp.gmail.com` (the first attempt exposed a real bug
  — `MimeMessageHelper` must be constructed with `multipart=true` to set
  alternative text). 227 backend tests pass.
## Production launch and after (December 2026)

### Email moves to Resend

- Brevo's account verification could not be completed, so transactional mail
  moved to **Resend** (SMTP `smtp.resend.com:587`, sending-only key, subdomain
  `mail.carlink.contact` verified with SPF, DKIM and MX, EU region, tracking off).
  No code change: `SmtpEmailSender` only needed new environment values.
- **Branded emails (from v1.1.3).** A shared `EmailLayout` gives every
  message the logo, Bricolage Grotesque headings and one footer. The logo is
  embedded inline (`cid:carlink-logo`) because Zoho blocked the remote image.
  All emails are now in English.
- v1.1.3 also fixed the password-reset `500` on the settings page.

### WhatsApp in production

- The test number was replaced by the business number on a production
  WhatsApp account, with the Meta app published (Live).
- The `carlink_alert` template was re-worded as purely transactional after Meta
  classified the first version as Marketing, and approved as Utility.
- Sends failed with error 10 until the system user got **full** access to the
  messaging account; failures are now logged as `WA_<code> (<title>)` (v1.1.6).
  See `docs/whatsapp.md`.

### Promo codes (v1.2.0)

- New `promo` module and `V19__promo_codes.sql`. The admin creates codes in
  Admin → Promo codes: 1 to 90% off, valid days in Tunisia time, optional
  usage limit, typed or generated. Every change is audited.
- The order page has a promo field with **Apply**: the discount (single sticker
  and pack of 2 only, never delivery) and the crossed-out old total show
  before the order is placed. Refusals explain why, in the buyer's language.
- `OrderPricing` now prices both the check and the checkout. The code is
  redeemed with one conditional `UPDATE` inside the order transaction, so the
  last use cannot be taken twice and a failed order returns it.
- The confirmation email, the order screen and the admin order details show
  the code and the discount.
- Tests: 12 rule tests, 2 end-to-end tests on Postgres, frontend field tests;
  516 backend and 45 frontend tests pass.
