# Deployment runbook (staging first, then production)

Nothing here has been run. No paid resource is created until you decide to.

## 0. Before any deploy
- Push the branch and confirm `backend-tests` and the APK build are green.
- Replace `__SUPPORT_EMAIL__` in `frontend/public/delete-account.html` and `privacy-policy.html`, and `__POLICY_DATE__` in the privacy policy.

## 1. Required production settings (the `prod` profile refuses to start without them)
| Variable | Rule enforced at startup |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `JWT_SECRET` | at least 32 bytes, not the dev default |
| `POSTGRES_HOST/PORT/DB/USER/PASSWORD` | password not the dev default |
| `REDIS_HOST/PORT/PASSWORD` | password not the dev default |
| `CORS_ORIGINS` | no `*`, no localhost |
| `APP_AWS_ENABLED` | `true` (S3 for documents, helpdesk photos, invoices) |
| `AWS_S3_BUCKET`, `AWS_REGION` | bucket not the dev default |
| `RAZORPAY_KEY_ID/KEY_SECRET/WEBHOOK_SECRET` | only if `RAZORPAY_ENABLED=true` (default `false`): live values, `RAZORPAY_MOCK_ENABLED=false` |
| `EMAIL_PROVIDER`, `BREVO_API_KEY`, `EMAIL_FROM_ADDRESS` | `brevo`, a key and a sender (section 1b) |

The dev passwords in `application.yml` and `docker-compose.yml` (`alpass123`, `alredis123`) are committed in a public repo: treat them as burned and never reuse them.

## 1b. Email (Brevo)
Every email (sign-in codes, password reset, invite codes, approvals, receipts, reminders, the admin digest) is sent through Brevo's transactional API (`operations/email/BrevoEmailSender`). Without `EMAIL_PROVIDER=brevo` the app only logs that an email would go (development); the `prod` profile refuses to start that way.

| Variable (SSM `/apartmentledger/<env>/`) | Value |
|---|---|
| `EMAIL_PROVIDER` | `brevo` |
| `BREVO_API_KEY` | the Brevo API key, stored as a **SecureString**. Never in a file, a chat or the repository |
| `EMAIL_FROM_ADDRESS` | a sender verified in Brevo, for example `no-reply@<yourdomain>` |
| `EMAIL_FROM_NAME` | optional, default `ApartmentLedger` |
| `EMAIL_REPLY_TO` | optional: an inbox someone reads. Without a mailbox on the domain, replies to `no-reply@` are lost |
| `EMAIL_DAILY_LIMIT` | optional, default `300` (the free plan's daily limit). `0` turns the limit off on a paid plan |
| `EMAIL_CRITICAL_RESERVE` | optional, default `60`: kept for sign-in codes, invites and approvals |

- **The daily limit.** Brevo's free plan sends 300 emails a day. The app counts what it sends per IST day in Redis. Once `EMAIL_DAILY_LIMIT - EMAIL_CRITICAL_RESERVE` emails have gone, it stops sending receipts, reminders and other non-critical mail for the rest of the day and logs `Email skipped: daily limit` once per kind. The in-app notification and push still go. Sign-in codes always go.
- **Authorize the server's IP in Brevo** (Security > Authorized IPs): staging's Elastic IP from `terraform output elastic_ip`. Production servers change address when they are replaced, so there turn IP blocking for API keys off (docs/production-high-availability.md). If Brevo blocks unknown IPs and this one is missing, every send fails even with a valid key.
- The free plan adds a "Sent with Brevo" footer to every email; a paid plan removes it.
- A failed email is logged with the masked address and never undoes what it was about; the OTP endpoint never tells the caller a send failed.
- Domain authentication (Brevo code, DKIM, DMARC) is done in Brevo and at your DNS provider. The steps are in the description of the pull request "L3: send email through Brevo, and mask emails in logs".

## 1c. Database roles (row-level security)
Tenant isolation is enforced by PostgreSQL row-level security (migration V23). The application sets the caller's society on every connection; rows of other societies are invisible and unwritable. For this to mean anything the application must **not** connect as a superuser or a role with `BYPASSRLS`. In `prod` the app refuses to start if it does (`RlsStartupCheck`).

Two roles:
- **Owner** (`al_owner`): runs Flyway migrations (`SPRING_FLYWAY_USER/PASSWORD`, and `SPRING_FLYWAY_URL`, which is required: see below). It owns the tables.
- **Application** (`al_app`): what `POSTGRES_USER` is set to. `NOSUPERUSER NOBYPASSRLS`, and only `SELECT, INSERT, UPDATE, DELETE` on tables plus `USAGE, SELECT` on sequences.

```sql
CREATE ROLE al_app LOGIN PASSWORD '<strong password>' NOSUPERUSER NOBYPASSRLS;
GRANT CONNECT ON DATABASE apartmentledger TO al_app;
GRANT USAGE ON SCHEMA public TO al_app;
ALTER DEFAULT PRIVILEGES FOR ROLE al_owner IN SCHEMA public
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO al_app;
ALTER DEFAULT PRIVILEGES FOR ROLE al_owner IN SCHEMA public
  GRANT USAGE, SELECT ON SEQUENCES TO al_app;
```
Run the migrations once as `al_owner`, then re-run `GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO al_app;` and the sequence equivalent for tables that existed before the default privileges. On RDS the master user is not a true superuser but is in `rds_superuser`, which bypasses RLS: do not use it as the application role.

**`SPRING_FLYWAY_URL` is required whenever `SPRING_FLYWAY_USER` is set.** Without a URL, Spring Boot builds Flyway's connection by deriving it from the application's DataSource, which `TenantDataSourcePostProcessor` wraps in `TenantAwareDataSource`. Spring cannot read the URL out of the wrapper, and startup fails with `UnsupportedDataSourcePropertyException: Unable to find suitable method for url`. Set it to the same database as the application, for example `jdbc:postgresql://postgres:5432/apartmentledger` on staging (the Compose service) or `jdbc:postgresql://<rds endpoint>:5432/apartmentledger?sslmode=require` in production. The integration tests set `spring.flyway.url` too (`PostgresRedisIT`), which is why CI does not catch a missing one.

Code that legitimately runs before a society is known (login, token refresh, registration, public invite lookup, the Razorpay webhook when `RAZORPAY_ENABLED=true`, startup seeding) is annotated `@SystemScope`, which bypasses RLS for that call only. New unauthenticated endpoints must be annotated too, or they will see no rows.

## 1d. Push notifications and SMS verification (both optional, both Firebase)
Both are off by default and the app and backend run without them.

**Firebase project (once):** create a project, add an Android app with the app's package name, enable Authentication > Phone, and for phone sign-in add the SHA-1 and SHA-256 of the signing key (debug and the Play upload key) under Project settings > Your apps. Cloud Messaging needs no extra step.

| Where | Setting | Meaning |
|---|---|---|
| Backend env | `FIREBASE_CREDENTIALS_BASE64` | Service-account JSON (Project settings > Service accounts > Generate key), base64-encoded. Required if either flag below is on, else the backend refuses to start |
| Backend env | `PUSH_ENABLED=true` | Send a push for every in-app notification |
| Backend env | `SMS_VERIFICATION_REQUIRED=true` | Resident and admin registration must carry a verified mobile number |
| GitHub repo variables | `FIREBASE_API_KEY`, `FIREBASE_APP_ID`, `FIREBASE_SENDER_ID`, `FIREBASE_PROJECT_ID` | Client settings baked into the APK/AAB (Project settings > Your apps). Identifiers, not secrets. Without them the build has no push and no phone verification |

Notes: the service-account key is a secret; never commit it. Firebase phone SMS is billed after a free quota and India delivery depends on Google's routing; check current Firebase pricing before turning `SMS_VERIFICATION_REQUIRED` on for real users. For testing, Firebase lets you register fixed test phone numbers with fixed codes. While the app is open, a push only refreshes the in-app bell; the system notification appears when it is in the background.

## 2. Target shape (single region, Mumbai `ap-south-1` is closest to Hyderabad)
Staging is one Graviton EC2 server. Production is built to survive failures: two or more servers behind a load balancer, with a live database standby and a shared Redis. Its set-up order, failure table and drills are in [production-high-availability.md](production-high-availability.md). Everything is in the repo: `infra/` (Terraform), `deploy/` (Compose, Caddy, start script, database roles) and `.github/workflows/deploy.yml`.

| Piece | Staging | Production |
|---|---|---|
| Server | EC2 `t4g.small` (2 GB, arm64), Amazon Linux 2023, Elastic IP, 20 GB gp3 | 2 of them in two zones, replaced automatically, behind an Application Load Balancer |
| Containers (`deploy/docker-compose.yml`) | Caddy, backend, Redis, Postgres (profile `staging-db`) | Caddy, backend. Redis is ElastiCache, two nodes |
| Database | Postgres 16 container on the server, daily `pg_dump` to S3 (DP2) | RDS PostgreSQL 16 `db.t4g.micro` with a standby in a second zone (Multi-AZ), private subnets, encrypted, deletion protection, 35-day backups, `rds.force_ssl`, master password managed by RDS |
| Files | S3 bucket, public access blocked, SSE-S3, CORS for PUT from the app, lifecycle on `backups/` and `releases/` | same, and deleted files can be restored for 30 days |
| Email | Brevo (not AWS); see section 1b | same |
| Network | VPC with public subnets (server) and private subnets; no NAT gateway; security group allows 80 and 443 only | same |
| Budget | AWS Budgets email alert at 80 % actual and 100 % forecast | same |

- **Caddy** terminates HTTPS (Let's Encrypt, renewed automatically; in production the load balancer does, with an ACM certificate) for three names from env vars: `<domain>` (the public site in `site/`), `app.<domain>` (the React build, with `/api/*` passed to the backend) and `api.<domain>` (Android; only `/actuator/health/*` is public). It sends HSTS, the web app's CSP (`deploy/csp.caddy`, generated by `npm run gen:csp`) and the other security headers. Staging uses the DuckDNS name the same way.
- **The backend** has no published port. Redis has a password, no published port and no persistence (rate limits and one-time codes only). The JVM sizes itself from the container's memory (`MaxRAMPercentage=75`) and exits on out-of-memory so Compose restarts it. Rate limits and OTPs are in Redis, and scheduled jobs are guarded by ShedLock, and production runs more than one server.
- **Secrets** live in SSM Parameter Store under `/apartmentledger/<env>/` (SecureString for secrets; one parameter per variable from section 1, plus `SPRING_FLYWAY_USER/PASSWORD/URL` for `al_owner`, `ACME_EMAIL`, `APP_DOMAIN`, `API_DOMAIN`, `SITE_DOMAIN` and, on staging, `DB_ROOT_USER/PASSWORD`). On boot, `deploy/start.sh` reads them with the instance role into root-only files on tmpfs (`/run/apartmentledger`) and starts Compose. Nothing secret is written to the repository or to the server's disk. The instance role can read only its own path, and use only its own bucket. Email goes to Brevo over HTTPS with the API key (section 1b), not through AWS.
- **Access to the server** is through SSM Session Manager only: no SSH port, no key pair. IMDSv2 is required.
- **Deploys:** run `deploy.yml` with the environment. (This describes staging; production starts new servers on the new release and stops the old ones when those are healthy.) It builds the arm64 image (pushed to GHCR), the web app and the site, uploads the bundle to `s3://<bucket>/releases/<sha>/`, runs `start.sh` on the server through SSM Run Command, and waits for `https://api.<host>/actuator/health/readiness` to report UP. AWS access uses GitHub OIDC with a role per environment (only `s3:PutObject` on `releases/` and `ssm:SendCommand` on its server).
- **Database roles:** `deploy/db-roles.sql` creates `al_owner` and `al_app` (section 1c). Run it once before the first deploy and once more after Flyway's first run.

Order to build it: `infra/bootstrap` (state bucket, local state), then `infra/envs/staging`, then `infra/envs/prod` (it reuses the GitHub OIDC provider staging creates). Every `terraform apply` waits for the owner's yes (DP2, DP3).

Prices come from the AWS pricing pages and the AWS Pricing Calculator for `ap-south-1`; DP1's pull request lists every resource and where its price comes from.

## 3. Release order
1. Create the DB and Redis, set the variables above, deploy the backend, confirm `/actuator/health/readiness` returns UP.
2. Point DNS at the HTTPS endpoint and check `https://<host>/api/v1/app/version-check`.
3. In GitHub, set repo variable `API_BASE_URL=https://<host>/api/v1` and `ALLOW_CLEARTEXT=false`, then run `mobile-release.yml` (needs the four `ANDROID_*` signing secrets).
4. Install the APK on a real phone and walk through: register society, invite, resident registration, generate bills, record a payment, add an expense with an invoice, file a complaint with a photo, delete a test account.
5. Play Console: follow `docs/play-store-checklist.md` (closed test with 12 testers for 14 days applies to new personal accounts).

## 4. Known gaps (not blocking an internal APK test)
- Complaint photos and posts written by a deleted user remain.
- Mobile numbers are collected but not verified (there is no SMS provider); sign-in OTPs are email-only.
