# Public site

Static pages served at `<domain>` (DP1's Caddyfile). No build step: edit the HTML directly.

- `index.html`, `features.html`, `contact.html`
- `privacy.html`, `terms.html`, `refund-policy.html`, `delete-account.html` (the URLs the Play listing and Razorpay activation ask for)
- `assets/site.css` uses the colours in `docs/design/tokens.json`; `assets/site.js` points "Open the web app" at `app.<this domain>`.

The policy pages are drafts. Have them reviewed before going live. `frontend/public/privacy-policy.html` and `delete-account.html` keep the same text for the app domain. Change both together.
