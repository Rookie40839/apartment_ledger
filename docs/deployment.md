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
| `RAZORPAY_KEY_ID/KEY_SECRET/WEBHOOK_SECRET` | live values, `RAZORPAY_MOCK_ENABLED=false` |

The dev passwords in `application.yml` and `docker-compose.yml` (`alpass123`, `alredis123`) are committed in a public repo: treat them as burned and never reuse them.

## 1b. Email (SES)
OTP login, password reset and notification emails are sent through Amazon SES. Before testing with real users:
- Verify the sender identity (`AWS_SES_FROM_EMAIL`, ideally a domain you own).
- New SES accounts start in sandbox, which only allows sending to verified addresses. Request production access in the SES console, or every resident's OTP email will fail. The app logs the failure and tells the user nothing, by design.
- Give the app's IAM role `ses:SendEmail` and `s3:PutObject/GetObject` on the bucket.

## 2. Target shape (single region, Mumbai `ap-south-1` is closest to Hyderabad)
- 2 app containers (the app is stateless: rate limits and OTPs are in Redis, scheduled jobs are guarded by ShedLock in Postgres).
- Application Load Balancer terminating HTTPS (ACM certificate), health check path `/actuator/health/readiness`, target deregistration delay at least 30 s to match graceful shutdown.
- Managed Postgres (RDS) and Redis (ElastiCache) in private subnets; S3 bucket with public access blocked and a CORS rule allowing PUT from the app.
- Cheaper start: one instance behind a Caddy or nginx reverse proxy with Let's Encrypt. An ALB is only worth its fixed hourly cost once you need two or more instances or zero-downtime deploys.

Cost: the ALB bills per hour plus per LCU-hour (AWS pricing page, Elastic Load Balancing). I could not confirm the current `ap-south-1` rates from the pricing page, so check them in the AWS Pricing Calculator before choosing.

## 3. Release order
1. Create the DB and Redis, set the variables above, deploy the backend, confirm `/actuator/health/readiness` returns UP.
2. Point DNS at the HTTPS endpoint and check `https://<host>/api/v1/app/version-check`.
3. In GitHub, set repo variable `API_BASE_URL=https://<host>/api/v1` and `ALLOW_CLEARTEXT=false`, then run `mobile-release.yml` (needs the four `ANDROID_*` signing secrets).
4. Install the APK on a real phone and walk through: register society, invite, resident registration, generate bills, record a payment, add an expense with an invoice, file a complaint with a photo, delete a test account.
5. Play Console: follow `docs/play-store-checklist.md` (closed test with 12 testers for 14 days applies to new personal accounts).

## 4. Known gaps (not blocking an internal APK test)
- Row-level security is enabled in the database, but I found no place where `TenantStatementInspector` is registered with Hibernate, and a `SET LOCAL` prefix only works inside a transaction. If the DB user is a superuser it bypasses RLS anyway. Treat it as not enforced: tenant isolation rests on `society_id` checks in the code. Making it real needs its own branch (non-superuser DB role, per-transaction tenant setting, a Postgres CI job).
- Complaint photos and posts written by a deleted user remain.
- Mobile numbers are collected but not verified (there is no SMS provider); sign-in OTPs are email-only.
