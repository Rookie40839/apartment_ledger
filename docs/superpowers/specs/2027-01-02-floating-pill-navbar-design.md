# Floating pill navbar (signed-in website)

Approved by shritan on 2027-01-02, from the mockup https://claude.ai/artifact/VdXFvZ8a3LZ3NpQHZqiPG4 .

**Why:** the sidebar listed 19 staff pages in one column. Pages are grouped, and only a small pill stays on screen.

**What people see**
- One translucent, fully rounded pill, centred, 16px from the top, on every signed-in page. It stays put while the page scrolls.
- Staff: Home, Billing, Accounts, Residents, Society, then the bell and the account button. A category opens a small menu. Pages a role may not open are left out, and a category with no pages is not shown.
- Residents: five direct links, then the bell and the account button.
- Account menu: name, role or apartment code, My Profile, Settings, Audit Log, Platform (platform team only), Sign out.
- Below 1024px the pill shows the current page; tapping it opens every page, grouped. The bottom tab bar stays as it was.

**Approaches considered**
1. Pill only, on every screen size: one pattern, but switching pages on a phone takes two taps.
2. Pill, plus the phone bottom tabs (picked by shritan): the main pages stay one tap away.

**Not in scope:** the Android app, the landing and sign-in pages, routes, permissions, page content.

**Removed:** sidebar, top bar with its scroll progress line, phone slide-in menu.
