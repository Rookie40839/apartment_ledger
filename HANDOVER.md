# ApartmentLedger: project handover

Accounting-first management app for one apartment society at a time: a committee (admin, accountant, auditor) and residents share one Android app. India-focused (rupees stored as integer paise, Razorpay, GPS check at resident registration).

## Stack
- **Mobile:** Flutter (`mobile/`), Riverpod, go_router, dio. The `android/` folder is generated in CI by `flutter create` and patched by `mobile/tool/patch_android_release.py`, so it is not committed.
- **Backend:** Java 21, Spring Boot 3.3, Spring Data JPA, Spring Security (JWT), Flyway (`backend/src/main/resources/db/migration`), PostgreSQL, Redis.
- **Web:** React + Vite (`frontend/`), currently the web client and the static pages in `frontend/public` (delete-account, privacy policy).
- **Cloud:** S3 (documents, helpdesk photos, expense invoices), SES (email), Razorpay (online payments).

## What exists
- Auth: password login, email OTP login and password reset, refresh tokens, rate limiting (Redis), invite-based registration for admins and residents, GPS check for residents, account deletion.
- Billing and accounting: bills, online and offline payments, receipts, late fees, double-entry ledger (immutable via DB triggers), trial balance, profit and loss, balance sheet, defaulters, collections, expenses (with invoice upload), recurring expenses, journal entries, exports.
- Operations: helpdesk (complaints, photos, timeline), notices, meetings with RSVP, anonymous polls (one vote per flat), discussions, documents, in-app notifications, audit log, dashboards, app version check.
- Mobile app screens for all of the above, by role.

## Known gaps
See `docs/deployment.md` (section 4) and the open list below.
- Row-level security is enforced in code and policies (V23, `@SystemScope`, `RlsStartupCheck`) but only when the app connects as a non-superuser role; see docs/deployment.md section 1c. Verified by `RlsDatabaseIT` in the `backend-rls` workflow.
- Elections: tables exist (migration V10) but there is no API or screen yet. Polls are done.
- No SMS provider, so mobile numbers are unverified. No push notifications.
- Integration tests (`*IT`) are not run in CI.
- Complaint assignment is not implemented.

## Working rules
- Money is `long` paise on the server and `int` paise in the app. Never floats.
- Every table with a `society_id` is filtered by the caller's society from the JWT, never from a client-supplied id.
- Ledger and audit rows are never updated or deleted; corrections are reversing entries.
- Run backend tests with `./mvnw test -Dtest='*Test'`. The mobile build and tests run in GitHub Actions (`mobile-apk.yml`).
- Deploying: `docs/deployment.md`. Releasing to Play: `docs/play-store-checklist.md`.
