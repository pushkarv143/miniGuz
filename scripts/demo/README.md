# Demo office (local development only)

Runs the app against a separate `mg_spe_demo` schema and fills it with a working office:
staff in every role, agents, sellers and buyers, plots at every stage, live listings,
bookings, payments (online and at the counter), leads, refunds, commissions, care and rewards.

```bash
bash scripts/demo/run-demo-backend.sh        # terminal 1: backend on :9090 (demo schema)
cd frontend && npm run dev                   # terminal 2: web app on :3000
BOOTSTRAP_ADMIN_EMAIL=superadmin@demo.minigaj.test BOOTSTRAP_ADMIN_PASSWORD='Boot#Strap2026x' \
  node scripts/demo/seed-demo.mjs target/demo-backend.log   # once, on an empty demo schema
```

To start over, use another schema: `DEMO_SCHEMA=mg_spe_demo2 bash scripts/demo/run-demo-backend.sh`.

## Accounts

Every demo account uses the test password `Demo#Plots2026!`. Staff sign in at `/admin/login`,
customers at `/login`.

| Who | Email | What they do |
|---|---|---|
| Super admin | superadmin@demo.minigaj.test | Everything |
| Admin | vikram.admin@demo.minigaj.test | Runs the platform (not other admins) |
| Property manager | priya.pm@demo.minigaj.test | Verification desk, listings, care |
| Sales manager | rohit.sm@demo.minigaj.test | Team leads and bookings, registry, approves commissions |
| Finance manager | neha.fm@demo.minigaj.test | Payments, refunds, commission payouts |
| Finance executive | arjun.fe@demo.minigaj.test | Records counter payments |
| Customer support | sunita.cs@demo.minigaj.test | Sees customers, bookings, leads |
| Agent | ravi.agent@demo.minigaj.test | Onboards sellers, registers plots, books for walk-ins |
| Agent (Ravi's downline) | sita.agent@demo.minigaj.test | Sales agent |
| Buyers | amit@, kavya@, deepak@, ananya@demo.minigaj.test | Customers on the website |

Sellers (Kamla, Mohan, Harish, Geeta, Suresh) were onboarded by Ravi with a phone number only;
they would sign in with an OTP (codes appear in `target/demo-backend.log`).
