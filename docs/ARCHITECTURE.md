# MiniGaj platform — target architecture

Status: proposal (2026-10-21). Combines the business model of the original code
(signup by mobile/OTP, PIN login, agent hierarchy, referrals, profiles, shared-plot
bookings, commissions, land verification, property care, portfolio) with the
security foundation built in phases 1–10 (IAM, RBAC with scopes, sessions, audit,
Flyway). The original implementation is kept for reference at commit `4cd6644`.

---

## 1. Goals and constraints

| Goal | What it means for the design |
|---|---|
| Large scale (lakhs of users, many agents, high read traffic on listings) | Stateless app nodes, shared state in Postgres/Redis, read-heavy paths cached, heavy work async |
| Money and land records | Strong consistency for bookings/payments, double-entry ledger, idempotent writes, full audit trail |
| Personal and legal data (Aadhaar/PAN, sale deeds) | Encrypted at rest, private object storage, least-privilege access, DPDP Act consent + retention |
| Mobile-first users in India | Login by phone OTP and app PIN, not only email/password; SMS/WhatsApp notifications |
| Small team today, bigger later | **Modular monolith** now, with hard module boundaries so a module can become a service later without a rewrite |

**Why not microservices now:** the README calls the system "event-driven
microservices", but one team, one database and no traffic yet do not need the
operational cost (distributed transactions, service discovery, N deploy pipelines).
A modular monolith with events through an outbox gives the same boundaries and lets
us split a module out (e.g. notifications, search) only when load or team size demands it.

---

## 2. Module map

```mermaid
flowchart LR
  subgraph Platform
    IAM[identity<br/>users, identities, sessions,<br/>roles, permissions, audit]
    PARTY[party<br/>customer & agent profiles,<br/>addresses, referrals, hierarchy]
    FILES[files<br/>object storage, scanning,<br/>signed URLs]
    NOTIFY[notification<br/>email, SMS, WhatsApp, push]
  end
  subgraph Business
    PROP[property<br/>plots, KYC, documents,<br/>land verification, media]
    LIST[listing<br/>inventory, units, pricing,<br/>publish, search]
    BOOK[booking<br/>reservations, buyers per plot,<br/>registry]
    PAY[payment<br/>payments, ledger,<br/>commissions, payouts]
    CARE[care<br/>property care contracts,<br/>inspections]
    PORT[portfolio<br/>holdings, valuation, resale]
    REWARD[rewards<br/>referral & system bonus]
  end
  PROP --> FILES
  LIST --> PROP
  BOOK --> LIST
  BOOK --> PAY
  PAY --> REWARD
  CARE --> PROP
  PORT --> BOOK
  PARTY --> IAM
  Business -. domain events (outbox) .-> NOTIFY
```

Rules that keep the monolith modular:
1. Each module owns its tables (prefix or Postgres schema); **no module reads another module's tables**.
2. Cross-module calls go through the other module's public `api` package (Java interfaces + DTOs), never its repositories or entities.
3. Side effects across modules (send SMS after booking, give referral bonus after first payment) go through **domain events** written to an outbox table in the same transaction.
4. Enforced by an ArchUnit test (or Spring Modulith) so violations fail the build.

Package layout per module: `com.miniGaj.<module>.{api, domain, application, infrastructure, web}`.

---

## 3. Identity and people (merging old + new)

### 3.1 What happens to every old concept

| Old code | New design |
|---|---|
| `PublicUser` / `UserDetails` / `ChannelUser` (3 user tables) | One `users` table (exists). Customer vs employee vs agent is `user_type` + roles, details live in profiles |
| `LoginDetails` list (EMAIL_ID, MOBILE_NO, APPLE_ID per user) | Sign-in ids live where they already are: `users.email` (+ `email_verified`), `users.phone` + `phone_verified_at` (unique among live users once verified), `oauth_accounts` for Google/Apple. No separate identities table, so nothing has to be kept in sync |
| OTP signup: generate-otp → verify-otp → complete-signup | Same 3-step UX, done safely: OTP hashed, 5 min TTL, max 5 attempts, resend cooldown, stored in `otp_challenges` (rate limits in Redis when enabled); SMS via provider adapter |
| Login with contact + login PIN | Password login (exists) **and** phone OTP login; PIN only as app quick-unlock (below) |
| `mPin` | Device-bound app PIN: hashed (Argon2), tied to one trusted device/session, max attempts then full re-login. Never emailed |
| `otpSecret`, `loginPin`, `mPin` in plaintext, emailed passwords | Removed for good. Accounts get an invitation / set-password link (exists) |
| `isEmailVerified` / `isPhoneVerified` | `users.email_verified` / `users.phone_verified_at` |
| `accountLocked`, `loginAttempts`, `lastLogin` | Already in `users` (lockout, failed attempts, last_login_at) |
| `role` string, `userRoleType` (SYSTEM_ADMIN…) | Roles + permissions with OWN/TEAM/BRANCH/ALL scope (exists) |
| dob, gender, maritalStatus, otherNo, whatsappNo, occupation, preferredLanguage | `customer_profiles` (1:1 with users) |
| profileCategory, investmentCategory, interested international markets, lumpsum budget, show-plots-by-occupation | Preference columns on `customer_profiles` (budget range, plot types, preferred markets); they drive recommendations/search defaults. `showPlotsByOccupation` becomes a search default, not a stored flag |
| `userRoleType` buyer / seller / both | `customer_profiles.intent` enum BUYER / SELLER / BOTH |
| `registrationMode` APP / WEB / ADMIN_PANEL, `userOnboardType` online/offline | `users.signup_channel` + `onboarded_by_user_id` |
| `Address` (1 per user) | `addresses` (many per user, type HOME / OFFICE / KYC; lat/long) |
| referralCode, referredByUserId, noOfRefAllowed | `referral_codes`, `referrals` (who referred whom, status), rewards in **rewards** module |
| termsAccepted = "N" | `consents` (type, version, accepted_at, ip) — needed for DPDP Act |
| Agent creates sub-agents (`createdBy`), status DRAFT until an admin approves; SYSTEM_ADMIN can't see SUPER_ADMIN | `agent_profiles` with `sponsor_user_id` + materialized `path` (hierarchy), `agent_code`, `status` PENDING_APPROVAL → ACTIVE / REJECTED, approval queue; visibility via permission scopes, with agent reach extended to their downline; privileged-role hiding already enforced by PrivilegeGuard |
| `Properties.isEmailDuplicateCheck` | Unique verified identity per type — always enforced (duplicates break login and payments) |

### 3.2 Tables

Built in phase 11 (`V6__identity_v2.sql`):

```
users            + phone_verified_at; email nullable (phone-only customers);
                   UNIQUE (phone) WHERE phone_verified_at IS NOT NULL AND deleted_at IS NULL
otp_challenges    (id uuid, phone, purpose LOGIN|VERIFY_PHONE, user_id, code_hash = HMAC,
                   attempts, expires_at, verified_at, signup_token_hash, consumed_at)
trusted_devices   (id uuid, user_id, device_name, secret_hash, pin_hash, failed_attempts,
                   last_used_at, revoked_at)
customer_profiles (user_id PK, date_of_birth, gender, marital_status, occupation, whatsapp_no,
                   alternate_no, preferred_language, intent, signup_channel, onboarded_by_user_id,
                   budget_min, budget_max, investment_categories[], preferred_markets[])
addresses         (id, user_id, type, line1, line2, village, tehsil, city, district, state,
                   country, postal_code, landmark, latitude, longitude, is_primary)
consents          (id, user_id, type TERMS|PRIVACY|MARKETING, version, granted, ip_address, created_at)
```

Built in phase 12 (`V7__agents_and_referrals.sql`):

```
agent_profiles    (user_id PK, agent_code UNIQUE, sponsor_user_id, path VARCHAR UNIQUE
                   ('/12/45/78/', varchar_pattern_ops index), status, approved_by, approved_at)
referral_codes    (code PK, owner_user_id, max_uses, used_count, expires_at)
referrals         (id, referrer_user_id, referred_user_id UNIQUE, code, status, created_at)
```

Module boundary in practice: IAM publishes `CustomerRegistered` (synchronous, same
transaction) from every sign-up path; the party module listens and creates the profile
and consent records. IAM never imports party code.

Agent hierarchy uses a materialized path (`path = '/12/45/78/'`): "everyone under me" is one
indexed prefix query (`path LIKE '/12/45/%'`), at any depth, with no database extension.
Downline reach is checked with `AuthorizationService.requireScope(...)` and a custom predicate
instead of a new scope value, so the OWN/TEAM/BRANCH/ALL model stays unchanged.

### 3.3 Signup and login flows

```mermaid
sequenceDiagram
  participant App
  participant API
  participant Redis
  participant SMS
  App->>API: POST /auth/otp/send {phone}
  API->>Redis: store HMAC(code), ttl 5m, attempts 0 (+ per-phone cooldown)
  API->>SMS: send code (after commit)
  App->>API: POST /auth/otp/verify {challengeId, code}
  API->>Redis: compare HMAC, count attempts
  API-->>App: LOGGED_IN + tokens (known customer) or SIGNUP_REQUIRED + signupToken (15 min, single use)
  App->>API: POST /auth/otp/register {signupToken, name, email?, acceptTerms, referralCode?}
  API-->>App: access + refresh tokens (session created)
  App->>API: POST /auth/devices {pin}  -> deviceId + deviceSecret (kept in Keystore / Keychain)
  App->>API: POST /auth/pin-login {deviceId, deviceSecret, pin}  (later sign-ins)
```

Phase 11 stores OTP challenges in Postgres (`otp_challenges`, row-locked guesses); phase 13
moves the counters to Redis. SMS goes through `SmsGateway` (`log` adapter for development,
`none` = disabled); a real provider (MSG91 / Twilio, DLT templates) is one more adapter.

Same API serves web (password or OTP) and mobile (OTP + device PIN). Nothing reveals
whether a phone has an account before the caller has proven they hold it.

---

## 4. Property, listing and booking (the core business)

### 4.1 Model

```mermaid
erDiagram
  PLOT ||--o| PLOT_KYC : has
  PLOT ||--o| LAND_VERIFICATION : has
  PLOT ||--o{ DOCUMENT : has
  PLOT ||--o{ MEDIA : has
  PLOT ||--o| LISTING : "published as"
  LISTING ||--o{ LISTING_UNIT : "split into"
  LISTING_UNIT ||--o{ BOOKING : "reserved by"
  BOOKING ||--o{ PAYMENT : "paid by"
  BOOKING ||--o| REGISTRY : "completed by"
  PAYMENT ||--o{ LEDGER_ENTRY : posts
  BOOKING ||--o{ COMMISSION : earns
```

- **plots**: owner, registered_by, team/branch (exists), public `uuid`, human code
  `PLT-26-000123` from a DB sequence (replaces `IdGenerator.getPlotId`, which can repeat
  ids), status machine DRAFT → KYC_SUBMITTED → VERIFIED → LISTED → SOLD / WITHDRAWN,
  `location geography(Point)` for map search.
- **plot_kyc** (exists) + **documents** table instead of path columns: one row per file
  (type SALE_DEED / MUTATION / TAX_RECEIPT / REGISTRY / ID_PROOF / ADDRESS_PROOF, file id,
  status, reviewed_by). Identity numbers (Aadhaar/PAN) stored encrypted, shown masked.
- **land_verification**: the ~33 checks from `LandVerificationHelper` as a checklist table
  (`check_code, result PASS/FAIL/NA, evidence_file_id, verified_by, verified_at`) instead of
  33 string columns — new checks need no migration, and each check is auditable.
- **listings** + **listing_units**: a plot can be sold whole or split among several buyers
  (`allowedUserPerPlot`, per-user carpet/registry area and amount in the old code). Each
  unit has area, price, status AVAILABLE / HELD / BOOKED / SOLD and a `version` column.
- **bookings**: buyer, unit, agent (code from the old `agentCode`), coupon, amounts, status
  INTERESTED → HELD (time-boxed) → BOOKED → PAID → REGISTERED / CANCELLED; history in an
  append-only `booking_events` table (replaces `PropertiesBookHistoryHelper`).
- **registry**: registry number and date per booking (old `isPlotRegistor`, `plotRegistorNumber`).

### 4.2 No double booking

Reserving a unit runs in one transaction:
`UPDATE listing_units SET status='HELD', held_by=?, held_until=now()+15m, version=version+1
 WHERE id=? AND status='AVAILABLE' AND version=?` — 0 rows updated means someone else got
it (HTTP 409). Expired holds are released by a scheduled job. No application-level locks,
works across any number of app nodes.

### 4.3 Money

- All amounts `NUMERIC(19,2)` + currency; never `String` (old booking used strings).
- **payments**: provider (Razorpay/Cashfree adapter), provider ref, status, **idempotency key**
  (unique) so retries never charge twice; provider webhooks verified by signature and
  de-duplicated.
- **ledger_entries**: double-entry (every payment, refund, commission, payout is balanced
  debit/credit). Balances are sums, never a mutable "balance" column.
- **commissions**: per booking per agent, from the agent's `commission_plan`
  (percentage/flat — the empty `CommissionType` enum gets PERCENTAGE / FLAT), status
  ACCRUED → APPROVED → PAID; multi-level (sponsor share) via the agent path.

---

## 5. Platform concerns (what makes it scale)

| Concern | Today | Target |
|---|---|---|
| App nodes | One instance | Stateless containers, N replicas behind a load balancer |
| Rate limits, OTPs, permission cache | In memory per instance (`InMemoryRateLimiter`, Caffeine) — wrong as soon as there are 2 nodes | Redis (shared counters, OTP store); permission cache in Redis or local cache with invalidation via Redis pub/sub |
| Files (KYC, media) | Local `uploads/` folder | S3-compatible object storage (S3 / MinIO), private bucket, server-side encryption, virus scan + content-type sniffing, short-lived signed URLs, `files` table with owner + checksum |
| Database | One Postgres | Postgres primary + read replica for search/reports; PgBouncer; partition `audit_logs`, `booking_events`, `ledger_entries` by month; PostGIS for geo |
| Search | none | Postgres full-text + PostGIS first; OpenSearch when listings × filters outgrow it (fed by events) |
| Async work | `@Async` email | Transactional **outbox** → worker (later Kafka/RabbitMQ) for SMS, email, push, search indexing, bonuses; retries + dead-letter |
| IDs | `pt.12345.re.yymmdd` (can collide) | Internal `bigint` identity, public `uuid` in APIs/URLs, human codes from sequences |
| API contract | Mixed: IAM envelope vs plot `status: "200"` strings | One envelope (`ApiResponse`) + error codes everywhere, Bean Validation on DTOs, cursor pagination, `Idempotency-Key` header on money endpoints |
| Observability | Log files (committed to git) | JSON logs to stdout with request/trace id, PII masked; Micrometer → Prometheus/Grafana; OpenTelemetry traces; alerts on error rate, latency, payment failures |
| Config / secrets | `.env` | Env vars from a secret manager; no secrets or logs in git |
| Delivery | manual | CI: build, tests (Testcontainers), ArchUnit, OWASP dependency check, Docker image; Flyway on deploy; blue-green |

---

## 6. Security and compliance

- Everything from phases 1–10 stays: argon2 passwords, short JWT + rotating refresh,
  session revocation, lockout, CSRF/CORS/CSP, permission + scope checks, audit log.
- **PII**: Aadhaar/PAN/phone encrypted at column level (envelope encryption, key in KMS),
  masked in API responses and logs; Aadhaar only as last 4 digits unless the role needs more.
- **Documents**: never public URLs; access through the API checks plot scope and returns a
  60-second signed URL; every download audited.
- **DPDP Act 2023 (India)**: recorded consent with version, purpose-limited fields,
  export-my-data and delete-my-account flows, retention job for rejected KYC files.
- **Money**: webhook signature checks, idempotency, maker-checker for payouts and refunds
  (permission + different approver).

---

## 7. Roadmap

Each phase ships with migrations, tests and docs, like phases 1–10.

| Phase | Scope | Brings back from old code |
|---|---|---|
| 11 Identity v2 ✅ | Phone OTP sign-up/login (SMS adapter), phone verification, trusted-device PIN, consents, `customer_profiles`, `addresses`, `/api/v1/me/*` and admin customer view | OTP signup, PIN login, profile + address fields |
| 12 Agents & referrals ✅ | `agent_profiles` with a materialised-path hierarchy (no extension needed), OWN = downline, approval queue, agent codes, referral codes, assisted customer onboarding | Agent registration, sub-agents, approval of DRAFT agents, referral fields |
| 13 Platform hardening ✅ | Request ids, ECS JSON logs (prod), actuator + Prometheus, optional Redis (shared rate limits + cache invalidation), files module (content-checked uploads, private storage), transactional outbox, idempotency keys, ArchUnit boundaries, global error envelope | — |
| 14 Property v2 ✅ | Plot status machine + history, sequence plot codes, documents table, AES-GCM encrypted ID numbers, 32-check land checklist, maker-checker review | KYC, land verification |
| 15 Listing & search ✅ | Listings WHOLE / SHARED units, Postgres full-text + radius search (public), favorites, inquiries routed to the plot's agent as leads | Business inventory, publish plot |
| 16 Booking ✅ | Row-locked unit holds (15 min), token / balance, expiry job, cancellation, registry, booking events | Book details/history |
| 17 Payments & commissions ✅ | Provider adapter (fake for dev), signed + de-duplicated webhooks, idempotency, double-entry ledger, automatic / approved refunds, settlement, agent + sponsor commissions with maker-checker payouts | Agent commission, payment method enums |
| 18 Care, portfolio, rewards ✅ | Care contracts + inspections with photos, valuations + gain, resale requests, referral rewards on first payment, bonus campaigns | Property care, portfolio, system bonus |
