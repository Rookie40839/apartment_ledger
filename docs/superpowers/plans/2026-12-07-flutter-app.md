# ApartmentLedger Flutter App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship an installable Android APK (single role-based app) that talks to the existing Spring Boot backend, built by CI on every push.

**Architecture:** Flutter app in `mobile/`. Feature-first folders (`lib/features/<area>/`), one shared `core/` (API client, session, money, theme). Riverpod providers wrap repositories; go_router redirects by role. No code generation; models are hand-written from the backend DTOs.

**Tech Stack:** Flutter stable, dio, flutter_riverpod, go_router, flutter_secure_storage, shared_preferences, razorpay_flutter, file_picker, url_launcher, open_filex, geolocator, intl, mocktail (tests).

**Spec:** `docs/superpowers/specs/2026-12-07-flutter-app-design.md`

## Global Constraints

- Package id `com.apartmentledger.app`; app name "ApartmentLedger"; Android minSdk 24.
- Money is `int` paise everywhere; only `formatPaise()` turns it into rupees (en_IN).
- API base URL from `--dart-define=API_BASE_URL`, overridable on device (stored in shared_preferences key `api_base_url`). Cleartext HTTP only in `android/app/src/debug/AndroidManifest.xml`.
- Paths are under `/api/v1`. Roles from `TokenResponse.role`: `SUPER_ADMIN`, `ADMIN`, `ACCOUNTANT`, `AUDITOR`, `RESIDENT`.
- The app never marks a bill paid; only server state after the Razorpay webhook does.
- No build_runner, freezed, json_serializable. Read the backend DTO (`backend/src/main/java/com/apartmentledger/**/dto`) before writing each model; strip `\r` when grepping (CRLF files).
- Every task ends with `flutter analyze` and `flutter test` clean, run by CI (they cannot run in the authoring VM). A milestone is "done" only when CI is green.
- Colours: Deep Indigo primary, Emerald accent, warm neutrals (copy values from `frontend/src/index.css`).

## Review Focus

1. Access token expires mid-use: one refresh, concurrent requests share it and are retried; failed refresh logs the user out.
2. Unknown or missing role string in a token: show a clear error and sign out, never crash.
3. Network down, timeout or 5xx: every list/detail screen shows an error with Retry, not a blank page.
4. Double tap on Pay, or pay then back-navigate: at most one order per bill; "Payment pending" shown until the server says paid.
5. Auditor (and other read-only roles) see no write actions; amounts of 0, negatives and crores format correctly.

---

### Task 0: Backend prep and first push

**Files:**
- Modify: `backend/src/main/java/com/apartmentledger/accounting/service/BillingService.java:47-55`
- Test: `backend/src/test/java/com/apartmentledger/accounting/service/BillingServiceTest.java`

**Interfaces:**
- Produces: `generateBills` throws `IllegalStateException`-mapped 4xx (use the project's existing business-exception type) when no billing config exists for the society.

- [ ] **Step 1:** Add test `generateBills_throwsWhenNoBillingConfig` asserting the exception and that `billingConfigRepository.save` is never called.
- [ ] **Step 2:** Replace the `orElseGet(...save...)` block with `orElseThrow(() -> new <existing exception>("Billing config not set for society"))`.
- [ ] **Step 3:** Update `.gitignore` so `backend/target`, `backend/backend.log`, `frontend/node_modules`, `frontend/dist`, `.env` stay out; confirm `.env` is not tracked (`git ls-files .env` is empty).
- [ ] **Step 4:** Commit pending work in two commits (backend/frontend work; billing fix), then `git push origin HEAD`. Maven is not in the authoring VM, so ask the user to run `./mvnw test` locally and report.

### Task 1: Scaffold and CI

**Files:**
- Create: `mobile/` (via `flutter create --org com.apartmentledger --project-name apartment_ledger mobile`), `mobile/pubspec.yaml` deps above, `.github/workflows/mobile-apk.yml`, `mobile/android/app/src/debug/AndroidManifest.xml`
- Test: `mobile/test/smoke_test.dart`

**Interfaces:**
- Produces: `class App extends ConsumerWidget` in `lib/app.dart`; `main.dart` wraps it in `ProviderScope`.

- [ ] **Step 1:** Write `smoke_test.dart`: pumps `App`, expects text "ApartmentLedger" on the splash.
- [ ] **Step 2:** Scaffold the project (no Flutter here: write the files by hand, including `android/` Gradle files from the current stable template, and tell the user the first CI run may need template fixes).
- [ ] **Step 3:** Workflow: on push to `main`, `subosito/flutter-action` stable, `flutter pub get`, `flutter analyze`, `flutter test`, `flutter build apk --release --dart-define=API_BASE_URL=${{ vars.API_BASE_URL }}`, upload `app-release.apk` artifact. Release builds use debug signing until Task 18.
- [ ] **Step 4:** Push; expected: workflow green and an APK artifact.

### Task 2: Core (money, API client, session storage)

**Files:**
- Create: `lib/core/money.dart`, `lib/core/api_client.dart`, `lib/core/token_store.dart`, `lib/core/api_config.dart`, `lib/core/api_error.dart`
- Test: `test/core/money_test.dart`, `test/core/api_client_test.dart`

**Interfaces:**
- Produces: `String formatPaise(int paise)` ("₹1,23,456.50", negatives "-₹10.00", 0 "₹0.00"); `class TokenStore { Future<Tokens?> read(); Future<void> save(Tokens t); Future<void> clear(); }`; `class Tokens { String access, refresh; String role; String userType; String societyId; }`; `class ApiClient { Dio dio; ApiClient(TokenStore, ApiConfig, {void Function() onSessionExpired}) }`; `class ApiError implements Exception { int? status; String message; }`; `ApiConfig { Future<String> baseUrl(); Future<void> setOverride(String?) }`.

- [ ] **Step 1:** Money tests: `formatPaise(0)`, `(5)`, `(12345650)`, `(-1000)`, `(10000000000)` (crores grouping).
- [ ] **Step 2:** ApiClient tests with a fake `HttpClientAdapter`: (a) 401 then refresh success retries once and succeeds; (b) three concurrent 401s trigger exactly one `/auth/refresh` call; (c) refresh failure calls `onSessionExpired` and clears tokens; (d) `/auth/login` and `/auth/refresh` themselves are never retried.
- [ ] **Step 3:** Implement. Interceptor adds `Authorization: Bearer`, shares one in-flight refresh `Future`, maps `DioException` to `ApiError` (use backend error body message when present).
- [ ] **Step 4:** Push; CI green.

### Task 3: Auth, session and role routing

**Files:**
- Create: `lib/features/auth/{login_screen,otp_login_screen,auth_repository,session_provider}.dart`, `lib/core/router.dart`, `lib/core/role.dart`
- Test: `test/core/role_test.dart`, `test/features/auth/session_provider_test.dart`

**Interfaces:**
- Consumes: `ApiClient`, `TokenStore`.
- Produces: `enum AppRole { resident, admin, accountant, auditor, superAdmin }` with `AppRole? AppRole.parse(String)`, `bool get canWrite` (false for auditor), `bool get isStaff`; `sessionProvider: AsyncNotifierProvider<SessionNotifier, Session?>`; `class Session { AppRole role; String societyId; String userType; }`; `login(email, password)`, `sendOtp(identifier)`, `verifyOtp(identifier, otp)`, `logout()` (posts `/auth/logout`, clears tokens).

- [ ] **Step 1:** Tests: `AppRole.parse('RESIDENT')`, `parse('ROLE_ADMIN')` handled, `parse('weird')` returns null; notifier with fake repo: unknown role from login results in error state and cleared tokens; stored tokens restore session on start.
- [ ] **Step 2:** Implement screens (email+password; OTP tab) and the long-press-logo dialog that edits the API URL override.
- [ ] **Step 3:** go_router `redirect`: no session goes to `/login`; resident to `/resident/*`; staff to `/admin/*`; cross-role paths redirect home.
- [ ] **Step 4:** Push; CI green. Ask the user to install the APK and log in against their local backend.

### Task 4: Resident shell and dashboard

**Files:** Create `lib/features/resident/{resident_shell,dashboard_screen,dashboard_repository}.dart`; Test `test/features/resident/dashboard_model_test.dart`.

**Interfaces:** Produces `class ResidentDashboard { int totalUnpaidAmount, pendingComplaints, upcomingMeetings, unreadNotices; factory fromJson }` from `GET /dashboard/resident`; bottom nav tabs Home, Dues, Helpdesk, Community, Documents.

- [ ] **Step 1:** Test `fromJson` with the four fields. **Step 2:** Implement shell and screen with loading, error+Retry, pull to refresh. **Step 3:** Push; CI green.

### Task 5: Resident dues, Razorpay, receipts, ledger

**Files:** Create `lib/features/resident/dues/{dues_screen,bill_detail_screen,payment_controller,dues_repository}.dart`, `lib/features/resident/ledger_screen.dart`, `lib/core/file_download.dart`; Test `test/features/resident/payment_controller_test.dart`.

**Interfaces:** Produces `class PaymentController extends Notifier<PaymentState>` with `Future<void> pay(String billId)` and states `idle, creatingOrder, checkout, pending, paid, failed(String)`; `Future<String> downloadPdf(String path, String filename)` (saves to temp, returns path, opens with open_filex). Uses `GET /resident/accounting/bills/flat`, `POST /resident/accounting/payments/create-order` body `{billId}`, `GET .../payments`, `GET .../payments/{id}/receipt`, `GET .../ledger`.

- [ ] **Step 1:** Tests: second `pay()` while not idle is ignored (one create-order call); after checkout success state is `pending` until the repository reports the bill paid (poll every 3s, up to 60s, then stay `pending` with a "Refresh" action); checkout cancel returns to `idle`.
- [ ] **Step 2:** Implement. Order response fields come from the backend (`RazorpayService`/`PaymentOrder`); read them first. Key id from the order response, never hard-coded.
- [ ] **Step 3:** Push; CI green. Test with Razorpay test mode.

### Task 6: Resident helpdesk

**Files:** Create `lib/features/helpdesk/{complaints_screen,new_complaint_screen,complaint_detail_screen,helpdesk_repository,attachment_uploader}.dart`; Test `test/features/helpdesk/reopen_rule_test.dart`.

**Interfaces:** Endpoints under `/resident/helpdesk` (categories, complaints list/create, timeline, comment, reopen, `attachments/upload-url`). Produces `bool canReopen(Complaint c, DateTime now)` true only within 7 days of resolution.

- [ ] **Step 1:** Tests for `canReopen` at day 6, day 7, day 8, and not-resolved. **Step 2:** Implement list, create (category, description, optional photo via presigned PUT), detail with timeline and comments. **Step 3:** Push; CI green.

### Task 7: Community (notices, meetings, discussions)

**Files:** Create `lib/features/community/{notices_screen,meetings_screen,discussions_screen,community_repository}.dart` (shared by resident and admin; write actions gated by `canWrite && isStaff`); Test `test/features/community/community_gating_test.dart`.

- [ ] **Step 1:** Widget test: resident sees acknowledge and RSVP, no "New notice"; admin sees "New notice", no RSVP. **Step 2:** Implement against `/community/*`. **Step 3:** Push; CI green.

### Task 8: Documents

**Files:** Create `lib/features/documents/{documents_screen,documents_repository}.dart`; Test `test/features/documents/documents_gating_test.dart`.

- [ ] Resident: list by category and download (`/resident/documents`). Admin: also upload (presigned URL), pin, archive, delete (`/operations/documents`). Test that resident view has no upload action. Push; CI green.

### Task 9: Admin shell and dashboard

**Files:** Create `lib/features/admin/{admin_shell,admin_dashboard_screen}.dart`; Test `test/features/admin/admin_dashboard_model_test.dart`.

- [ ] Read `AdminDashboardResponse`, mirror it in a model with a `fromJson` test. Tabs: Dashboard, Billing, Ledger, Helpdesk, More. Auditor gets the same tabs with write actions hidden. Push; CI green.

### Task 10: Admin billing

**Files:** Create `lib/features/admin/billing/{generate_bills_screen,manage_bills_screen,record_payment_screen,billing_repository}.dart`; Test `test/features/admin/billing/record_payment_validation_test.dart`.

- [ ] Endpoints: `/admin/accounting/bills/generate`, `/bills`, `/bills/{id}/void`, `/waive-late-fee`, `/payments/offline`, `/payments`. Validation: offline amount > 0, entered in rupees, converted to paise with no float rounding (parse string, not double); tests for "10", "10.5", "10.55", "10.555" (rejected), "". Void and waive need a confirm dialog. Show the server's error when generate fails because billing config is missing. Push; CI green.

### Task 11: Expenses

**Files:** Create `lib/features/admin/expenses/{expenses_screen,add_expense_screen,recurring_screen,expenses_repository}.dart`; Test reuses the paise parser from Task 10 (`lib/core/money.dart: int? parseRupeesToPaise(String)` moved there with its tests).

- [ ] Endpoints `/admin/accounting/expenses`, `/expenses/categories`, `/expenses/recurring`. Push; CI green.

### Task 12: Ledger and reports

**Files:** Create `lib/features/admin/reports/{ledger_screen,trial_balance_screen,defaulters_screen,collections_screen,pnl_screen,balance_sheet_screen,reports_repository}.dart`; Test `test/features/admin/reports/report_models_test.dart`.

- [ ] Read `BalanceSheetResponse`, `ProfitAndLossResponse`, `FlatLedgerEntryDto`; model tests from their field lists. Excel exports (`/export` endpoints) download via `downloadPdf`-style helper renamed `downloadFile`. Push; CI green.

### Task 13: Admin helpdesk

**Files:** Create `lib/features/admin/helpdesk/{admin_complaints_screen,admin_complaint_detail_screen,helpdesk_analytics_screen}.dart`.

- [ ] Endpoints `/admin/helpdesk/*` (status, assign, comment, timeline, attachments, analytics). Status/assign/comment only for `ADMIN`/`SUPER_ADMIN` (matches backend `@PreAuthorize`); accountant and auditor read-only. Test in `test/features/admin/helpdesk/role_gating_test.dart`. Push; CI green.

### Task 14: Flats and invites

**Files:** Create `lib/features/admin/{flats/flats_screen,invites/invites_screen}.dart`.

- [ ] `/admin/flats` (list, create, update, deactivate resident), `/admin/invites` (create, list, revoke). Invite creation shows a copyable and shareable link/code. ADMIN/SUPER_ADMIN only. Push; CI green.

### Task 15: Settings, audit log, notifications

**Files:** Create `lib/features/admin/{settings/billing_settings_screen,audit/audit_log_screen}.dart`, `lib/features/notifications/notifications_screen.dart`.

- [ ] Billing config get/post (`/admin/settings/billing`), audit log list (`/admin/audit`), notifications (`/operations/notifications`, mark read, mark all read) with unread badge in both shells. Push; CI green.

### Task 16: Registration flows

**Files:** Create `lib/features/auth/register/{society_register_screen,admin_invite_screen,resident_invite_screen,gps_capture}.dart`; Test `test/features/auth/register/invite_link_parse_test.dart`.

- [ ] Invite entry accepts a pasted link or token (`parseInviteToken(String)`; tests for full URL, bare token, whitespace, garbage), calls `GET /invite/{token}/info`, then the matching `/admin/register` or `/residents/register`. Society and resident registration capture GPS with geolocator; permission denied shows an explanation and a retry, not a crash. Push; CI green.

### Task 17: Version check

**Files:** Create `lib/core/version_check.dart`; Test `test/core/version_check_test.dart`.

- [ ] `bool isOlder(String current, String min)` (semver compare, "1.10.0" > "1.9.0"). On launch call `GET /app/version-check`; below `minSupportedVersion` shows a blocking update screen opening `updateUrl`; failure to reach the endpoint never blocks the app. Push; CI green.

### Task 18: Release signing and Play Store readiness

**Files:** Modify `mobile/android/app/build.gradle`, `.github/workflows/mobile-apk.yml`; Create `mobile/android/key.properties.example`, `docs/play-store-checklist.md`.

- [ ] Release signing reads `key.properties` or CI secrets (`ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); the workflow also builds `app-release.aab`. The keystore is never committed. Checklist doc covers: Console account, privacy policy URL, data-safety form, app icon, screenshots, closed testing, and the user's backend deployment first. Push; CI green with a signed AAB once secrets are set.

---

## Self-review

- **Spec coverage:** goals 1 to 4 map to Tasks 3 to 16 and Task 1; registration flows, version check and release signing are Tasks 16 to 18; backend billing fix and commit are Task 0. Non-goals have no tasks.
- **Interfaces:** `parseRupeesToPaise` is first needed in Task 10 and relocated in Task 11 (named in both). `AppRole.canWrite/isStaff` from Task 3 gates Tasks 7, 8, 9, 13, 14.
- **Review Focus coverage:** item 1 Task 2; 2 Task 3; 3 Tasks 4, 5 (error + Retry pattern, Task 4 test of error state added there); 4 Task 5; 5 Tasks 2, 7, 9, 13.
- **Known risk:** nothing compiles until CI runs, so expect template and version-drift fixes at Task 1 and after each push.
