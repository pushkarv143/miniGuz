#!/usr/bin/env bash
# Starts the backend against a separate demo schema (default mg_spe_demo) of the database in
# .env, so demo data never mixes with your dev data. Output goes to target/demo-backend.log,
# which seed-demo.mjs reads for invitation links. Development only.
set -euo pipefail
cd "$(dirname "$0")/../.."

SCHEMA="${DEMO_SCHEMA:-mg_spe_demo}"
BASE_URL="$(grep -E '^DATABASE_URL=' .env | cut -d= -f2- | sed -E 's/\?.*$//')"

export DATABASE_URL="${BASE_URL}?currentSchema=${SCHEMA}"
export DATABASE_SCHEMA="$SCHEMA"
# Test-only first admin; seed-demo.mjs changes the password on first sign-in.
export BOOTSTRAP_ADMIN_EMAIL="superadmin@demo.minigaj.test"
export BOOTSTRAP_ADMIN_PASSWORD="Boot#Strap2026x"
export EMAIL_PROVIDER=log SMS_PROVIDER=log
export REQUIRE_EMAIL_VERIFICATION=false RATE_LIMIT_ENABLED=false
export REFRESH_COOKIE_SECURE=false GOOGLE_COOKIE_SECURE=false
export FRONTEND_URL="http://localhost:3000" ADMIN_FRONTEND_URL="http://localhost:3000"

mkdir -p target
exec ./mvnw -q -B spring-boot:run -Dspring-boot.run.jvmArguments="-Dspring.jpa.show-sql=false" > target/demo-backend.log 2>&1
