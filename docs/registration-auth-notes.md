# Registration: what the server enforces (read before mobile Task 16)

Read on 2026-12-08 from `RegistrationController`, `RegistrationService`, `PublicInviteController`,
`InviteService`, `AuthService`, `SecurityConfig`, the three request DTOs and the web pages in
`frontend/src/pages/auth/`.

## Endpoints (all public in `SecurityConfig.PUBLIC_ENDPOINTS`)

| Call | Body / result |
|---|---|
| `POST /api/v1/societies/register` | `SocietyRegisterRequest` -> 201 `{societyId, societyName, aptCodePrefix, adminId, adminEmail}` |
| `GET /api/v1/invite/{token}/info` | -> `{societyName, flatNumber, role}`; 404 "Invite not found"; 400 "Invite is expired or already used"; 429 after 20 calls a minute per IP |
| `POST /api/v1/admin/register` | `AdminRegisterRequest` (token, fullName, email, mobile, password) -> 201 `{adminId, email, role, societyId}` |
| `POST /api/v1/residents/register` | `ResidentRegisterRequest` (token, fullName, email, mobile, password, ownershipType, moveInDate, lat?, lng?, locationAccuracyM?) -> 201 `{residentId, aptCode, email, locationMatch, societyId}` |

None of them return tokens. The user signs in afterwards with `POST /auth/login`.

## Enforced

- Bean validation: required fields; email shape (`@Email`); password 8+ chars; society name 200,
  street 300, city and state 100 chars max; PIN exactly 6 characters; `flatCountApprox` >= 1;
  society `lat` and `lng` not null.
- Invite token: SHA-256 of the raw string is looked up, so the token is case-sensitive. Raw tokens
  are `UUID.randomUUID().toString()` (lowercase, hyphenated). Used and expired (7 days) tokens are
  rejected. The token is marked used on success.
- The invite's role picks the endpoint: RESIDENT only on `/residents/register`; ADMIN, ACCOUNTANT,
  AUDITOR only on `/admin/register` (400 otherwise).
- Admin email unique across all admins (409 on `/admin/register`). Resident email unique within the
  society (409).
- Duplicate society: same name and PIN -> 409 "Society already registered in this PIN code".
- New accounts are created `ACTIVE`.

## Not enforced

- **Email verification: none.** Accounts are ACTIVE at once and `/auth/login` works immediately.
  No verify endpoint exists. The mobile app therefore has no email verification step.
- **Resident mobile OTP: not enforced.** `registerResident` compares Redis `verified:{mobile}` with
  the *invite token* (wrong value), and only logs a warning on mismatch. `/auth/otp/send` also
  rejects mobile identifiers (email only, per backend hardening H2), so a mobile OTP cannot be sent.
  The mobile app does not ask for one.
- Mobile number format: any non-blank string.
- PIN digits: length only; "ABCDEF" passes.
- Coordinates: no range check, no check that they came from GPS. Manual entry is therefore accepted
  (the app offers it for the society, with `locationAccuracyM: null`). Stored as DECIMAL(10,7).
- Resident GPS is optional. Without it `locationMatch` is null.
- `locationMatch` (GREEN <= 500 m, YELLOW <= 1000 m, else RED; configurable) is informational only:
  RED residents are still ACTIVE.
- The invite's `email` is not compared with the email the person registers with.
- `registerSociety` does not check that the admin email is free; the DB unique key fails and the
  client gets a generic 500.

## Server and web disagree (or the server disagrees with itself)

1. Web resident page requires GPS; the server does not.
2. Web RED message says "more than 100m away" and "admin approval may be required"; the server's
   thresholds are 500 m / 1000 m and nothing requires approval.
3. Web never calls `/invite/{token}/info`; it only learns a token is bad on submit.
4. Web admin and resident pages only take the token from the link's query string; there is no
   way to type a code.
5. `SecurityConfig` lists `/api/v1/auth/invite/validate` and `/api/v1/auth/admin-invite/validate`;
   no controller serves them.
6. Login looks up admins first by email, then residents. A resident whose email belongs to an admin
   can never sign in as the resident. Residents are only unique per society, so the same resident
   email in two societies makes `findByEmail` ambiguous at login.
