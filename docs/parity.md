# Android and web parity

One row per feature. **Android** is the Flutter app in `mobile/`, **Web** is the React app in
`frontend/`. Status as of 14 Dec 2026 (WB2). Legend: ✅ done, 🟡 partly, ❌ missing.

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
| Approvals queue for admins (FT5) | ✅ | ❌ | WB3 |
| Platform page for pending societies (FT5) | ❌ | ❌ | Backend endpoints exist; no client yet. WB3 (web) |

## Resident money

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Dues list | ✅ | ✅ | |
| Bill detail | ✅ | ✅ | WB2 |
| Razorpay checkout | ✅ | ✅ | WB2: polls the bill every 3 s for 60 s until the webhook marks it paid; never marks paid itself |
| Payment history and receipt PDF | ✅ | ✅ | WB2 |
| Resident credit (advance) | ✅ | ✅ | WB2 |
| Own ledger and ledger PDF (FT4) | ✅ | ✅ | WB2 |

## Admin money

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Generate bills | ✅ | ✅ | |
| Bills list, void, waive late fee | ✅ | 🟡 | Web lists bills only. WB3 |
| Record offline payment | ✅ | ✅ | |
| Flagged payments review | ✅ | ❌ | WB3 |
| Credit and refunds | ✅ | ❌ | WB3 |
| Special charges (FT2) | ✅ | ❌ | WB3 |
| Expenses | ✅ | ✅ | |
| Recurring expenses | ✅ | ❌ | WB3 |
| Expense budgets and over-budget banner (FT2, DS4) | ✅ | ❌ | WB3 |
| Manual journal | ✅ | ❌ | WB3 |
| Trial balance | ✅ | ✅ | |
| Flat ledger | ✅ | ❌ | WB3 |
| Collections, defaulters, P&L, balance sheet, expense reports | ✅ | 🟡 | Web has defaulters only. WB3 |
| Report downloads, XLSX and PDF (FT4) | ✅ | ❌ | WB3 |
| Late-fee waiver log (DS4) | ✅ | ❌ | WB3 |
| Billing settings | ✅ | ✅ | |

## Operations

| Feature | Android | Web | Notes |
| --- | --- | --- | --- |
| Helpdesk: list, create, status | ✅ | ✅ | |
| Helpdesk: photos, detail with timeline, reopen within 7 days | ✅ | ❌ | WB3 |
| Helpdesk: assignment (admins) and status rules (FX7) | ✅ | ❌ | WB3 |
| Helpdesk analytics (DS4) | ✅ | ❌ | WB3 |
| Notices, meetings, discussions | ✅ | ✅ | |
| Notice expiry and meeting minutes (FT3) | ✅ | ❌ | WB3 |
| Polls, one vote per flat (admins create, FT3) | ✅ | ❌ | WB3 |
| Documents | ✅ | ✅ | Re-test against current size limits in WB3 |
| Flats and residents | ✅ | ✅ | |
| Invites | ✅ | ✅ | |
| Audit log | ✅ | ✅ | Module and date filters (FT3) on Android only. WB3 |
| Notifications list | ✅ | ❌ | Web has the unread bell only. WB3 |
| Push notifications | ✅ FCM | ❌ | WB4 (web push, iPhone after Add to Home Screen) |
| House ads (DS2) | ✅ | 🟡 | Web shows a placeholder strip. WB4 |
| Canva look (DS1 to DS4) | ✅ | ❌ | WB4 |
| Installable app (PWA) | n/a | ❌ | WB4 |
| Content Security Policy | n/a | ✅ | WB2: meta tag in the built index.html; `deploy/csp.caddy` for the Caddy header (DP1 imports it) |
