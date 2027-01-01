# ApartmentLedger: project handover

An accounting-first management app for one apartment society at a time. A committee (admin, accountant, auditor) and the residents share one Android app. It is built for India: rupees are stored as integer paise, residents pay the society's own UPI ID or bank account and submit the UTR for an admin to confirm, and they get a GPS check when they register.

## Stack
- **Mobile:** Flutter (`mobile/`), Riverpod, go_router and dio. This is the main client. CI generates the `android/` folder with `flutter create` and patches it with `mobile/tool/patch_android_release.py`, so the folder is not committed.
- **Backend:** Spring Boot 3.3 (source level Java 17, built and tested on JDK 21 in CI), Spring Data JPA, Spring Security (JWT), Flyway (`backend/src/main/resources/db/migration`, V1 to V26), PostgreSQL 16 and Redis.
- **Web:** React + Vite (`frontend/`). It is the older web client. Its `public/` folder holds the static delete-account and privacy-policy pages. The public copies are the ones in `site/`, served at the site's own address.
- **Cloud:**
  - S3 for documents, helpdesk photos and expense invoices
  - Brevo for email (transactional API, `operations/email`; not AWS). Every email goes through `EmailSender`, with a daily budget for the free plan
  - Firebase (optional) for push notifications and SMS verification of mobile numbers

## What exists
- **Auth:**
  - password login, email OTP login and password reset
  - refresh tokens and rate limiting (Redis)
  - invite-based registration for admins and residents
  - GPS check for residents, and optional SMS verification of the mobile number
  - change password and account deletion. Deletion anonymises the person and keeps the accounting records.
- **Billing and accounting:**
  - bills, with per-flat billing amounts
  - UTR payments: residents submit a reference, an admin confirms or rejects it, and only then do the bill and ledger change
  - offline payments recorded by the committee, flagged-payment review and receipts
  - Razorpay code is kept behind `RAZORPAY_ENABLED=false`
  - each resident's advance (credit) account
  - late fees, with a 30-day window and waivers
  - voiding bills
  - a double-entry ledger, made immutable by DB triggers
  - validated manual journals
  - trial balance, profit and loss, balance sheet, defaulters and collections
  - expenses (with invoice upload), recurring expenses and exports
- **Operations:**
  - helpdesk: complaints, photos, timeline, assignment and status transitions, closing without resolving
  - notices, meetings with RSVP and discussions
  - polls: admins create them, residents vote (one anonymous vote per flat), and committee members always see the results
  - documents, in-app and push notifications, audit log, dashboards and the app version check
- **Mobile app:** screens for all of the above, by role.

## Logic fixes F1 to F11 (all merged)
F1 resident advance account · F2 never drop a captured online payment, lock bills on payment · F3 late fee window, voiding part-paid bills, waiver after payment · F4 people lifecycle (deletion guard, move-out, recipients) · F5 manual scheduler triggers only for the caller's society · F6 report correctness and the IST calendar · F7 helpdesk transitions and notifications · F8 validated manual journals · F9 exception mapping · F10 flagged payment review, per-flat billing, change password · F11 every `*IT` runs in CI against real PostgreSQL and Redis.

## Not built
- **Elections:** deferred. The tables exist (migration V10), but there is no API or screen. Polls cover voting for now.

## Known gaps
See `docs/deployment.md` (section 4) for the deployment-side list.
- Row-level security (V23, `@SystemScope`, `RlsStartupCheck`) only takes effect when the app connects as a non-superuser role; see `docs/deployment.md` section 1c. `RlsDatabaseIT` in the `backend-rls` workflow checks it.
- Push and SMS verification work only once Firebase is configured (section 1d). Without it the app runs, but there are no pushes and mobile numbers stay unverified.

## Working rules
- Money is `long` paise on the server and `int` paise in the app. Never floats.
- Every table with a `society_id` is filtered by the caller's society, taken from the JWT and never from a client-supplied id.
- Ledger and audit rows are never updated or deleted. Corrections are reversing entries.
- Business dates are IST (`AppTime`), whatever the host's time zone.
- Tests:
  - `./mvnw test -Dtest='*Test'` runs the unit tests.
  - `./mvnw test -Dtest='*IT,!RlsDatabaseIT'` runs the integration tests. It needs Docker for Testcontainers.
  - The mobile analysis, tests and APK build run in GitHub Actions (`mobile-apk.yml`).
- Deploying: `docs/deployment.md`. Releasing to Play: `docs/play-store-checklist.md`.
