# Backend hardening alongside the Flutter app

Date: 2026-12-08. Status: draft, awaiting approval. Runs in parallel with `2026-12-07-flutter-app.md`.
Decided by Shritan: OTP login yes; expense invoice upload real but optional; RLS, rate limiting, caching and load balancing all in scope.

## Findings that shape the work (verified in code unless marked)
- OTP **login does not exist** in the backend. `/auth/otp/verify` returns only a verification token (stored in Redis, checked once in `RegistrationService:205`). The web OTP tab is a stub. `sendOtp` logs the OTP and sends nothing.
- Existing `*IT` classes use `@WebMvcTest` with mocks. **Tenant isolation is not tested against a real database anywhere.**
- App DB user (`aluser`) is the Postgres superuser in docker, so RLS (V9, FORCE) is bypassed. Activating it will break every code path that reads tables before a tenant is known (login, refresh, registration, webhook, `@Scheduled` jobs). [Likely; the CI run in H1 will list them.]
- `@Scheduled` jobs (late fees 02:00, recurring expenses 01:00) have no lock: with two instances behind a load balancer each would run twice (duplicate ledger entries).
- No actuator/health endpoint, no `server.forward-headers-strategy`, so a load balancer cannot health-check and client IPs would be wrong for rate limiting.
- No forgot-password endpoint. (Not in scope unless approved; real users will need it.)

## Order and tasks
**H1 Rate limiting (first, small).** `RateLimiter.tryAcquire(key, max, window)` on Redis INCR+EXPIRE; HTTP 429 with `Retry-After`; fail open if Redis is down (logged). Limits: login 10 per 15 min per email and 30 per 15 min per IP; OTP send 3 per 10 min per identifier and 10 per hour per IP; OTP verify 5 wrong tries then the OTP is deleted. Client IP from `X-Forwarded-For` only when forwarded headers are enabled (H6). Unit tests with a fake Redis.
**H2 OTP (email via SES).** `sendOtp` emails through `SesEmailService`; mobile identifiers return 400 "email only" (SMS in India needs DLT registration; later). OTP never logged outside the `dev` profile. Same 200 response whether or not the email is registered. New `POST /auth/otp/login {identifier, otp}` returns `TokenResponse` (admin lookup then resident, as `login` does), using purpose `LOGIN`. Flutter OTP tab calls it.
**H3 Expense invoices (optional).** `ExpenseRequest.invoiceS3Key` replaces the mock filename; new `GET /admin/accounting/expenses/invoice-upload-url` reusing `DocumentService` type/size rules and key prefix `societies/{id}/expenses/`; server rejects a key outside that prefix or containing `..`. Absent key means no invoice. Flutter: optional "Attach invoice" with a nudge when skipped.
**H4 Load-balancer readiness.** Add actuator health (`/actuator/health` only exposed), `server.forward-headers-strategy: framework`, graceful shutdown, ShedLock (Redis provider) on both `@Scheduled` jobs, a test that two concurrent runs create one set of entries. A written check that nothing else holds per-instance state (OTP and rate limits are already Redis). ALB infrastructure as CDK is a separate deliverable after H5 (Task H8).
**H5 RLS for real.** (a) CI job with Postgres and Redis service containers and real-DB integration tests. (b) Dev init script creating role `al_app` (NOSUPERUSER, NOBYPASSRLS, not table owner), V21 grants, Flyway runs as the owner, the app as `al_app`. (c) Test that `current_user` is neither superuser nor bypassrls, and that a query with tenant A set returns no tenant B rows. (d) Run the real-DB suite, list every path that breaks. (e) Add an explicit system-context mechanism (policy allows rows when `app.system_context = 'on'`, set only by named code paths: login lookup, refresh, registration, webhook, schedulers), one test per path. (f) `TenantStatementInspector` validates the tenant id as a UUID before use. This is the riskiest task; it lands on its own branch and merges only when the real-DB suite is green.
**H6 Caching (last, small).** Spring Cache on Redis, keys always prefixed with the society id, TTL 60 s for the dashboards and 10 min for expense and document categories; billing config evicted on save. Never cached: bills, payments, ledger, balances, reports. Tests: cache hit, society A never sees society B's entry, eviction on save. Honest note: at pilot size the gain is small; this is cheap insurance, not a fix for a measured problem.
**H7 Prod validator.** Extend `ProdSecretsValidator` to reject the default DB and Redis passwords.
**H8 ALB (CDK).** ALB, target group on `/actuator/health`, two instances, HTTPS cert, security groups. Needs your AWS account and domain; I write it, you deploy it.

## Flutter impact
OTP tab becomes real (Task 3); 429 and "email only" messages shown as readable text; optional invoice attach in Task 11; no caching on the client.

## Non-goals
SMS OTP, forgot-password (flag only), changing the tenancy model, moving to FastAPI.

## Needs a call from Shritan
1. OK with **email-only OTP** for v1?
2. Add **forgot password** (email OTP reset)? Recommended: without it, a forgotten password locks out a user until an admin intervenes.
3. H5 may temporarily break login in a branch until system-context paths are in; OK to keep it off `main`/the APK build until green?
