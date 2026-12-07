# ApartmentLedger Flutter app: design

Date: 2026-12-07. Status: draft, awaiting approval.

## Intent
Shritan needs an installable Android app (APK) so real people can use ApartmentLedger on their phones. The React web app exists and works. The Flutter rewrite was decided in Nov 2026 for team comfort. First goal: an APK that can be sideloaded and tested. Second goal, later: Play Store release. Backend deployment comes after the first APK.

## Known (stated by user or verified in repo)
- One app, tenant-based, with role-based login: resident, admin, accountant, auditor (super admin exists in backend).
- Java Spring Boot backend stays. About 82 endpoints under /api/v1 (auth, admin/accounting, resident/accounting, helpdesk, community, documents, dashboard, notifications, flats, invites, registration, audit).
- Backend runs on localhost only. Not deployed.
- Razorpay for payments. Webhook is the only authority that marks a bill paid.
- Existing web screens to port: 3 registration flows, login (password and OTP), resident (dashboard, dues, complaints, documents, community), admin (dashboard, generate and manage bills, record payment, expenses, ledger, reports, helpdesk, community, documents, flats, invites, settings, audit log).
- This VM cannot compile Flutter. Builds happen in GitHub Actions (repo Rookie40839/apartment_ledger per notes) or on Shritan's machine.

## Goals
1. Signed-in user lands in the right role experience and can do that role's core jobs.
2. Resident can see dues, pay through Razorpay, get receipts, raise and track complaints, read notices, view documents.
3. Admin and accountant can bill, record payments, log expenses, see ledger and reports, handle complaints, post notices.
4. A CI workflow produces a downloadable APK on every push.

## Non-goals
iOS, FastAPI migration, push notifications (FCM), offline mode, biometric login, in-app society analytics beyond what the web shows, elections and polls (removed in V16).

## Anti-goals
- Claiming the app works before CI builds it and Shritan has run it.
- Inventing JSON shapes. Models are written from the backend DTOs, not guessed.
- Any client-side decision that a bill is paid.

## Constraints
- Cannot run `flutter analyze` or build here, so code is kept plain: no code generation (no build_runner, freezed, json_serializable). Hand-written models.
- Backend source files use CRLF; tools must strip \r when grepping.
- Antigravity-style fake "done" reports are not acceptable; every milestone ends with a green CI build.

## Approaches considered
- A. I write the whole app, CI builds the APK, Shritan installs and reports back. Chosen.
- B. Prompts for Antigravity to write and compile. Slower, past reports unreliable.
- C. Capacitor wrapper around the React app. Fastest, but abandons the Flutter decision.

## Design (my calls, not agreed by Shritan)
- Location: `mobile/` in the repo. Package id `com.apartmentledger.app`, app name "ApartmentLedger".
- Stack: Flutter stable, Dart, `dio` (HTTP and refresh interceptor), `flutter_riverpod` (state), `go_router` (role-guarded routes), `flutter_secure_storage` (tokens), `razorpay_flutter`, `file_picker`, `url_launcher` and `open_filex` (receipts, documents), `geolocator` (registration GPS), `intl`.
- API base URL: build-time `--dart-define=API_BASE_URL=...`, plus a hidden override on the login screen (long-press logo) saved on device, so the same APK can point at a laptop on Wi-Fi or a tunnel. Cleartext HTTP allowed in the debug manifest only.
- Navigation: after login, role decides the shell. Resident: Home, Dues, Helpdesk, Community, Documents. Admin, accountant, auditor: Dashboard, Billing, Ledger and reports, Helpdesk, More (community, documents, flats, invites, settings, audit). Auditor is read-only; write actions hidden by role, and the backend still enforces.
- Money: all amounts are paise (BIGINT) end to end, formatted as rupees only in the UI.
- Payments: app calls create-order, opens Razorpay checkout, then polls the payment or bill until the webhook marks it paid. The app never marks paid itself.
- Files: presigned upload URLs for complaint attachments and documents; downloads via the download endpoints.
- Milestones, each ending in a green CI APK:
  1. Scaffold, CI, theme, API client, login, token refresh, role shell, resident dashboard.
  2. Resident dues, Razorpay pay, receipts, ledger.
  3. Resident helpdesk, community, documents.
  4. Admin dashboard, bill generation and management, record payment, expenses.
  5. Admin ledger, reports, helpdesk, community, documents.
  6. Flats, invites, settings, audit log, registration flows (society, admin invite, resident invite with GPS).
  7. Polish, error states, app version check against /api/v1/app/version-check, release signing setup for the Play Store.
- Backend work in parallel, only where the app needs it: commit the 101 pending files, fix the silent billing-config creation in BillingService.generateBills (throw instead), run the existing ITs where Maven is available.

## Assumptions
- Package id and app name above are acceptable.
- Testing before deployment uses a backend on Shritan's laptop reachable from the phone (same Wi-Fi or a tunnel).
- Razorpay stays in test mode until deployment.

## Open questions
1. Is the GitHub repo connected and are Actions enabled? Pushing needs Shritan's go-ahead.
2. Which Android phones will test (matters for minSdk; default 24)?
3. Logo and brand colours: reuse the web palette (Deep Indigo, Emerald)? Default yes.

## Recommendations (not requirements)
- Do deployment (EC2 or RDS, HTTPS) right after milestone 3, so testers can use it away from your Wi-Fi.
- Play Store: create the Console account ($25) early, since new personal accounts likely need a closed test before production. Verify the current rule before planning dates.
