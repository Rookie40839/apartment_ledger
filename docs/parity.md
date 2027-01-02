# Android and web parity

One row per feature. **Android** is the Flutter app in `mobile/`, **Web** is the React app in
`frontend/`. Status as of 15 Dec 2026 (WB4). Legend: ✅ done, 🟡 partly, ❌ missing.

Sources: the gap table in *ApartmentLedger website plan for iOS and PC users*, the FT1 to FT6
and DS1 to DS4 work, and the routes in `frontend/src/App.tsx`.

## Session and account

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Token refresh on every call | ✅ | ✅ | WB1: every web call goes through the axios client; 0 raw `fetch(` left |
| Refresh token storage | ✅ secure storage | ✅ HttpOnly cookie | WB1: `X-Client: web` gets an HttpOnly, Secure, SameSite=Strict cookie; access token in memory only |
| Password login | ✅ | ✅ | |
| Email code (OTP) login | ✅ | ✅ | WB2: /auth/otp/send + /auth/otp/login |
| Forgot password | ✅ | ✅ | WB2: RESET_PASSWORD code + /auth/password/reset |
| Change password | ✅ | ✅ | WB2, Profile page. New refresh token only in the cookie |
| Profile (GET /auth/me) | ✅ | ✅ | WB2, for residents and admins |
| Delete account | ✅ | ✅ | WB2, Profile page; the static `public/delete-account.html` stays for the Play listing |

## Registration and approval

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Society, admin and resident registration with GPS | ✅ | ✅ | |
| Email verification code (FX4) | ✅ | ✅ | WB2, all three registration forms |
| SMS phone check (Firebase) | ✅ | 🟡 | WB2: Firebase JS SDK, invisible reCAPTCHA, shown when /app/config says so. Not tried against a real Firebase project yet (needs the VITE_FIREBASE_* settings) |
| "Waiting for approval" screen (FT5) | ✅ | ✅ | WB2: /account-status on ACCOUNT_PENDING_APPROVAL or ACCOUNT_REJECTED |
| Approvals queue for admins (FT5) | ✅ | ✅ | WB3: /admin/approvals, approve or reject with a reason (max 500), distance and accuracy shown. Admins only |
| Platform page for pending societies (FT5) | ❌ | ✅ | WB3: /admin/platform, only for PLATFORM_ADMIN tokens; approve, or reject with a reason. Android has none (not in any prompt) |

## Resident money

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Dues list | ✅ | ✅ | |
| Bill detail | ✅ | ✅ | WB2 |
| UTR submit (pay the society's UPI or bank account, enter the UTR) | ✅ | ✅ | W1 web, M1 app. Waits for the committee to confirm; neither client marks a bill paid |
| Payment history and receipt PDF | ✅ | ✅ | WB2 |
| Resident credit (advance) | ✅ | ✅ | WB2 |
| Own ledger and ledger PDF (FT4) | ✅ | ✅ | WB2 |

## Admin money

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Generate bills | ✅ | ✅ | |
| Bills list, void, waive late fee | ✅ | ✅ | WB3: Void and Waive late fee with a required reason, same rules as the server |
| Record offline payment | ✅ | ✅ | |
| Payments to confirm (submitted UTRs) | ✅ | ✅ | W2: Payments & Adjustments > To confirm; M2: Billing > Payments |
| Society payment details (UPI ID, bank account, QR) | ✅ | ✅ | W2: Settings > Payment details; M2: More > Payment details |
| Flagged payments review | ✅ | ✅ | WB3: Payments & Adjustments > Flagged, confirm or reject with a note |
| Credit and refunds | ✅ | ✅ | WB3: Payments & Adjustments > Credit; refund capped at the flat's credit, note required |
| Special charges (FT2) | ✅ | ✅ | WB3: Payments & Adjustments > Special charge |
| Expenses | ✅ | ✅ | WB3: amounts parsed to paise without floats |
| Recurring expenses | ✅ | ✅ | WB3: list and add (monthly, day 1 to 28, same cron as Android) on the Expenses page. Pausing is not offered: the server has no endpoint for it |
| Expense budgets and over-budget banner (FT2, DS4) | ✅ | ✅ | WB3: Monthly budgets panel with usage bars and the over-budget banner on the Expenses page |
| Manual journal | ✅ | ✅ | WB3: Payments & Adjustments > Journal; a flat is required for receivable and advance accounts |
| Trial balance | ✅ | ✅ | |
| Flat ledger | ✅ | ✅ | WB3: Reports > Flat ledger, with XLSX download |
| Collections, defaulters, P&L, balance sheet, expense reports | ✅ | ✅ | WB3: Reports tabs with block, flat, date and category filters |
| Report downloads, XLSX and PDF (FT4) | ✅ | ✅ | WB3: 11 downloads tried locally, all non-empty |
| Late-fee waiver log (DS4) | ✅ | ✅ | WB3: Payments & Adjustments > Waivers |
| Billing settings | ✅ | ✅ | |

## Operations

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Helpdesk: list, create, status | ✅ | ✅ | |
| Helpdesk: photos, detail with timeline, reopen within 7 days | ✅ | 🟡 | WB3: detail, timeline and reopen done and tried. Photo upload (presigned PUT, up to 3, 5 MB) is built but only reached the presign step locally, because local runs have no S3. Test against the staging bucket in DP2 (14 Dec 2026) |
| Helpdesk: assignment (admins) and status rules (FX7) | ✅ | ✅ | WB3: only the FX7 moves are offered; a note is required for Resolved and for Open to Closed |
| Helpdesk analytics (DS4) | ✅ | ✅ | WB3: counts and average resolution time above the list |
| Notices, meetings, discussions | ✅ | ✅ | |
| Notice expiry and meeting minutes (FT3) | ✅ | 🟡 | WB3: notice expiry, meeting RSVP and minutes download done. Minutes upload (PDF, 10 MB) is built but needs S3, so it is untested until staging (DP2, 14 Dec 2026) |
| Polls, one vote per flat (admins create, FT3) | ✅ | ✅ | WB3: admins create and close; residents vote once per flat, results after voting or closing |
| Documents | ✅ | 🟡 | WB3: list and download for admins (the server allows only SUPER_ADMIN and ADMIN, so the page is now hidden from accountants and auditors). Upload against the size limits needs S3: test in DP2 (14 Dec 2026) |
| Flats and residents | ✅ | ✅ | |
| Invites | ✅ | ✅ | |
| Audit log | ✅ | ✅ | WB3: module, action and date filters, paged 50 at a time |
| Notifications list | ✅ | ✅ | WB3: paged list, mark one or all read, links open the matching web page |
| Push notifications | ✅ FCM | 🟡 | WB4: FCM web push built (permission only after a tap, token to /devices as platform web, iPhone only from the Home Screen app). Not tried end to end: needs the Firebase web app settings and VAPID key (DP0), so retest on staging in DP2 (15 Dec 2026) |
| House ads (DS2) | ✅ | ✅ | WB4: GET /ads on the same screens as Android; none on payment, receipt, sign-in, registration or account pages |
| Canva look (DS1 to DS4) | ✅ | ✅ | WB4: theme generated from docs/design/tokens.json; floating pill with grouped pages on every screen, plus the tab bar on phones |
| Installable app (PWA) | n/a | ✅ | WB4: manifest, icons, service worker (shell only, never /api), new-version bar, iPhone Add to Home Screen hint |
| Public site (privacy, terms, refund, delete account) | n/a | ✅ | WB4: static pages in site/, served at <domain> by DP1 |
| Content Security Policy | n/a | ✅ | WB2: meta tag in the built index.html; `deploy/csp.caddy` for the Caddy header (DP1 imports it) |
