# MiniGaj frontend

React 18 + TypeScript + Vite single-page app for both audiences:

| Area | Routes | Sign-in |
|---|---|---|
| Public | `/login`, `/register`, `/forgot-password`, `/reset-password`, `/verify-email`, `/auth/google` | customer endpoint, Google |
| Customer | `/dashboard`, `/properties`, `/favorites`, `/enquiries`, `/bookings`, `/profile`, `/settings` | |
| Back-office | `/admin/login`, `/admin/dashboard`, `/admin/users[/:id]`, `/admin/roles[/:id]`, `/admin/permissions`, `/admin/sessions`, `/admin/audit-logs`, `/admin/settings`, `/admin/account`, `/admin/activate-account`, `/admin/reset-password` | back-office endpoint only |

## Run locally

```bash
# 1. backend (from the repo root): http://localhost:9090
./mvnw spring-boot:run

# 2. frontend: http://localhost:3000
cd frontend
npm install
npm run dev
```

The dev server proxies `/api` to the backend, so the browser sees a single origin and the
HttpOnly refresh cookie works without CORS. The backend `.env` should contain:

```
FRONTEND_URL=http://localhost:3000
ADMIN_FRONTEND_URL=http://localhost:3000/admin
REFRESH_COOKIE_SECURE=false   # plain http on localhost only
```

## How auth works in the browser

- **Access token: memory only** (`src/api/client.ts`), never `localStorage`. A page reload
  restores the session by calling `POST /api/v1/auth/refresh` with the HttpOnly cookie plus
  the `X-CSRF-Protection: 1` header.
- On `401 TOKEN_EXPIRED` a request is retried once after a refresh. Refreshes are shared within
  a tab and serialised across tabs (Web Locks API), because the server rotates refresh tokens and
  treats a reused one as theft.
- `SESSION_REVOKED` / failed refresh -> signed out.

## Authorization in the UI

UI checks only decide what is *shown*; **the backend authorises every request again.**

- Route guards (`src/auth/guards.tsx`): `PublicRoute`, `AuthenticatedRoute` (with user type and the
  forced-password-change redirect), `RoleRoute`, `PermissionRoute` (`permission` / `anyOf` / `allOf`).
- `<Can permission="USER_CREATE">…</Can>` for buttons and sections.
- `useAuth()` exposes `hasPermission`, `hasAnyPermission`, `hasAllPermissions`, `hasRole`.
- The admin sidebar (`src/layouts/AdminLayout.tsx`, `ADMIN_MENU`) shows only sections whose
  permissions the user holds.

Properties, leads, bookings, payments, favorites, enquiries and reports are placeholders: their
backend APIs do not exist yet, but their routes are already guarded by the right permissions.

## Scripts

| | |
|---|---|
| `npm run dev` | dev server on :3000 |
| `npm test` | Vitest (route guards, `<Can>`, menu, API client refresh logic, login page) |
| `npm run typecheck` | `tsc -b` |
| `npm run build` | type-check + production build to `dist/` |
