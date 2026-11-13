# MiniGaj Enterprise Platform - Backend

This repository contains the backend service for the MiniGaj Enterprise Platform, a real-estate (land/plot) marketplace: owners register and verify plots, buyers search and book them (whole or in shared units), payments and agent commissions are booked on a double-entry ledger, and owners keep using the platform for property care and portfolio tracking.

It is a **modular monolith**: one deployable Spring Boot app with hard module boundaries (checked by ArchUnit), so a module can become its own service later without a rewrite. The full design and roadmap are in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## 🚀 Tech Stack

*   **Language:** Java 21
*   **Framework:** Spring Boot 4.0.x (Web MVC, Data JPA, Security, Actuator)
*   **Database:** PostgreSQL, schema owned by Flyway; full-text search via `tsvector`
*   **Optional:** Redis (shared rate limits and cache invalidation across nodes)
*   **Observability:** request ids, ECS JSON logs (prod), Micrometer + Prometheus
*   **Frontend:** React 18 + Vite + TypeScript (`frontend/`)
*   **Build Tool:** Maven

## 🏗️ Modules

| Module (`com.miniGaj.com.*`) | What it owns |
|---|---|
| `iam` | Users, password and phone-OTP login, trusted-device PIN, JWT sessions, roles/permissions with OWN / TEAM / BRANCH / ALL scopes, admin APIs |
| `party` | Customer profiles, addresses, consents, agent network (sponsor hierarchy, approval), referral codes, assisted customer onboarding |
| `common`, `files`, `notification` | Platform: sequences, transactional outbox, idempotency keys, field encryption (AES-GCM), request ids, Redis, content-checked uploads, notifications |
| `property` | Plots, status machine + history, documents, media, 32-check land verification, maker-checker review |
| `listing` | Listings (WHOLE or SHARED units), public search (text + radius), favorites, inquiries |
| `booking` | Row-locked unit holds, token/balance, expiry, cancellation, registry |
| `payment` | Payment provider adapter, signed webhooks, ledger, refunds, settlement, agent commissions |
| `care`, `portfolio`, `rewards` | Property-care contracts and inspections, valuations and resale, referral rewards and bonus campaigns |

`iam` and `party` never depend on the business modules; business modules talk to each other only through `*Api` interfaces and outbox events.

### Main endpoints (all under `/api/v1`)

| Area | Endpoints |
|---|---|
| Auth | `/auth/login`, `/auth/backoffice/login`, `/auth/customer/register`, `/auth/otp/send`, `/auth/otp/verify`, `/auth/otp/register`, `/auth/pin-login`, `/auth/devices`, `/auth/refresh`, `/auth/logout` |
| Me | `/me`, `/me/profile`, `/me/addresses`, `/me/consents`, `/me/referral`, `/me/favorites`, `/me/inquiries`, `/me/portfolio`, `/me/rewards` |
| Agents | `/agents`, `/agents/{userId}/approve`, `/agents/{userId}/reject`, `POST /customers` (agent onboards a customer) |
| Plots | `/plots`, `/plots/{plotId}/documents`, `/plots/{plotId}/media`, `/plots/{plotId}/checks/{check}`, `/plots/{plotId}/submit`, `/plots/review-queue`, `/plots/{plotId}/approve`, `/plots/{plotId}/reject` |
| Listings | `GET /listings` (public search), `POST /listings`, `/listings/{listingId}`, `/listings/{listingId}/publish`, `/listings/{listingId}/inquiries`, `PUT /me/favorites/{listingId}` |
| Bookings | `/bookings`, `/bookings/{bookingId}/cancel`, `/bookings/{bookingId}/registry`, `POST /bookings/{bookingId}/payments` (needs `Idempotency-Key`) |
| Money | `/payments`, `/payments/webhooks/{provider}`, `/refunds/pending`, `/commissions`, `/ledger/balances` |
| After sale | `/care/contracts`, `/portfolio/valuations`, `/portfolio/resale-requests`, `/rewards/campaigns`, `/rewards/grants` |
| Admin | `/admin/users`, `/admin/roles`, `/admin/permissions`, `/admin/branches`, `/admin/customers` |

Every endpoint is guarded by a permission (`@RequirePermission`) or explicitly marked public; startup fails if one is not. Swagger UI lists the full contract at `/swagger-ui.html` in dev.

The pre-IAM endpoints `/authanticate/v1/**`, `/user/v1/**` and `/plot/v1/**` are retired and answer `410 Gone` with the replacement.

## 🛠️ Prerequisites

*   [JDK 21](https://jdk.java.net/21/)
*   [Maven](https://maven.apache.org/) (or the provided `mvnw` wrapper)
*   [PostgreSQL](https://www.postgresql.org/) running locally
*   Node 20+ for the frontend

## ⚙️ Configuration & Setup

1.  **Clone the repository:**
    ```bash
    git clone https://github.com/AdvanceLearnGit/backend_spe.git
    cd backend_spe
    ```

2.  **Environment:** copy `.env.example` to `.env` and fill it in. The important values:
    ```properties
    DATABASE_URL=jdbc:postgresql://localhost:5432/<database>
    DATABASE_USERNAME=...
    DATABASE_PASSWORD=...
    DATABASE_SCHEMA=mg_spe
    JWT_SECRET=...
    DATA_ENCRYPTION_KEY=...   # base64 32-byte AES key
    ```
    `DATA_ENCRYPTION_KEY` encrypts ID numbers on plot documents. **Back it up and never commit it**: if it is lost, those values can no longer be read.

    The schema is managed by Flyway migrations in `src/main/resources/db/migration`; Hibernate only validates the entities against it (`ddl-auto=validate`). Add a new `V<n>__*.sql` migration for every schema change.

3.  **Build and test:**
    ```bash
    ./mvnw clean install
    ```

4.  **Run:** the app defaults to the `dev` profile, which logs SMS codes instead of sending them and enables the fake payment provider's "simulate capture" endpoint.
    ```bash
    ./mvnw spring-boot:run
    ```
    The server starts on port 8080; health is at `/actuator/health`.

5.  **Frontend:**
    ```bash
    cd frontend && npm install && npm run dev
    ```

### Before going live

*   Plug in a real SMS provider (`SmsGateway`) and payment provider (`PaymentGateway`); dev uses a logging SMS gateway and a fake payment gateway.
*   Keep `payment.simulation-enabled=false` outside dev.
*   Enable Redis (`platform.redis.enabled=true`) when running more than one app node.

## 📁 Project Structure

*   `src/main/java/com/miniGaj/com/`: one package per module (see the table above).
*   `src/main/resources/db/migration/`: Flyway migrations (schema + permission seeds).
*   `src/test/java/`: integration tests per module, an end-to-end marketplace test, and `ArchitectureTest` for module boundaries.
*   `frontend/`: React + Vite app (customer pages and `/admin`).
*   `docs/ARCHITECTURE.md`: target architecture and roadmap.
