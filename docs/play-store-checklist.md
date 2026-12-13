# Google Play release checklist

Policy facts below were read from Google's pages on 2026-12-09. Re-check before submitting, Google changes these.

## 1. Account type decides your timeline
- A **personal** developer account created after 13 Nov 2023 must run a **closed test with at least 12 testers, opted in continuously for 14 days**, before it can apply for production access. Internal and open tests do not count. Source: https://support.google.com/googleplay/android-developer/answer/14151465
- An **organization** account is exempt but needs a D-U-N-S number, which can take weeks.
- Plan on about three weeks from first upload to production. Recruit the 12 testers (classmates, ACM chapter, society committee members) before the first closed-test upload.

## 2. Build requirements
- **Target API level 36 or higher** for new apps and updates (required since 31 Aug 2026). Source: https://support.google.com/googleplay/android-developer/answer/11926878 . `mobile/tool/patch_android_release.py` pins `targetSdk = 36`.
- Upload an **.aab**, not an .apk. The `mobile-release` workflow builds a signed one.
- `versionCode` comes from `--build-number=${{ github.run_number }}`, so it always increases. `versionName` comes from `version:` in `mobile/pubspec.yaml` (currently 0.1.0; set 1.0.0 before the first release).
- Release builds are HTTPS only. The workflow fails unless the repo variable `API_BASE_URL` starts with `https://`.

## 3. One-time signing setup
1. Create an upload key (keep a backup in two places; if you lose it you must ask Play to reset the upload key):
   `keytool -genkeypair -v -keystore upload-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload`
2. Add four repository secrets: `ANDROID_KEYSTORE_BASE64` (`base64 -w0 upload-keystore.jks`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
3. Set repository variable `API_BASE_URL` (e.g. `https://api.yourdomain.in/api/v1`) and `ALLOW_CLEARTEXT=false` (for the APK workflow).
4. In Play Console enrol in **Play App Signing** (default for new apps). Google holds the app signing key; you only hold the upload key.
5. Run the **mobile-release** workflow (Actions tab, or push a tag `v1.0.0`) and download the `apartment-ledger-aab` artifact.
Never commit `key.properties`, `*.jks` or `*.keystore` (they are in `.gitignore`).

## 4. Account deletion (required)
Apps that let users create an account must offer deletion **in the app and on the web**, and the web URL goes in the Data safety form. Source: https://support.google.com/googleplay/android-developer/answer/13327111
- In app: Settings > Delete account (see backend/app task A5).
- Web: `frontend/public/delete-account.html` is served at `/delete-account.html` on your web domain. **Before submitting, replace `__SUPPORT_EMAIL__` in that file with a real mailbox you monitor** and put the page URL in the Data safety form.
- Backend: `POST /api/v1/auth/delete-account` anonymizes the account (see `AccountDeletionService`). Complaint photos and posts written by the user are not removed; the page and the in-app text say so. Decide whether that is acceptable before launch.
- When deleting, personal data must go; accounting records are kept in anonymized form. Say so on the page.

## 5. Store listing and App content forms
- [ ] App name, short description (80 chars), full description, 512x512 icon, 1024x500 feature graphic, 2+ phone screenshots.
- [ ] **Privacy policy URL** (public page). Required because the app handles personal data.
- [ ] Content rating questionnaire (IARC).
- [ ] Target audience: adults only (not for children).
- [ ] Ads declaration: **the listing must declare "Contains ads"**. The app shows house ads from our own backend (DS2: `GET /api/v1/ads`, managed by platform admins), labelled "AD", never on payment, receipt, registration, OTP or delete-account screens. No ad network or ad SDK is used, so no advertising ID is collected.
- [ ] **Data safety form.** Answer from what the code actually does (verify each against the code before submitting):

| Data | Collected | Why | Shared |
|---|---|---|---|
| Name, email, phone number | Yes | Account, invites, login codes | No (processors only, see below) |
| Precise/approximate location | Yes, at registration only | Society location; resident presence check | No |
| Photos | Yes, only when a user attaches one to a complaint | Helpdesk | No |
| Payment info | Handled by Razorpay; the app does not store card data | Paying maintenance | Razorpay is a payment processor |
| Documents / files | Yes, uploaded by admins | Society documents | No |
| Device or other IDs | Not intentionally; confirm no analytics SDK is added | | |

  Data is encrypted in transit (HTTPS). Users can request deletion (section 4).
- [ ] Declare permissions: location is used only during registration. If the manifest keeps ACCESS_FINE_LOCATION, be ready to justify it in review.

## 6. Pre-launch checks
- [ ] Install the release build on at least two real phones (one older Android) and run: sign-up with invite code, login, pay a bill in Razorpay **live mode** with a small amount and refund it, receipt PDF, complaint with photo, admin generate bills.
- [ ] Razorpay: live keys, webhook URL pointing at production, webhook secret set.
- [ ] Backend deployed behind HTTPS with production secrets (the ProdSecretsValidator task), backups on.
- [ ] Test accounts and credentials for Google's reviewers in the "App access" section, since the app needs a login. Provide an admin and a resident demo account in a demo society.

## 7. Go / no-go
Go only when every box above is ticked, the 14-day closed test is complete, and no crash or payment bug was reported in the last week of testing.
