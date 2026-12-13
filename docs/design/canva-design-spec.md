# ApartmentLedger: design spec from the Canva recording

Source: `Home - Canva - Google Chrome 2026-12-12 22-58-49.mp4` (4m24s). It walks through the Canva Code page "ApartmentLedger – Mobile app screens", which holds 28 tappable screens (Access 4, Resident 10, Admin & Accounting 11, Shared 3). Reference crops are in `design/frames/`.

## Before anything else: which code is "the app"

- **`main` holds only a 3-file Flutter stub** (59 lines, a "ApartmentLedger" text in the middle of the screen). PR #1 was merged on 8 Dec while its branch was still at the scaffold commit; 30+ commits were pushed to that branch afterwards and never reached `main`.
- **The real Flutter app (85 Dart files, ~10.4k lines) lives on `fix/logic-audit`**, which contains `feat/assign-push-sms`, which contains `fix/b1-operations-s3-security`. None of it is merged.
- The redesign is built on `fix/logic-audit`. Merging that chain into `main` is a separate decision for you.

## Design system (sampled from the video frames)

Colors were sampled from pixels, so they are close but not exact [Likely]. Fonts are a guess [Guessing]: Canva's export did not show font names.

| Token | Hex | Used for |
|---|---|---|
| page | `#EDF2EE` | Scaffold background (pale sage) |
| surface | `#FFFFFF` | Cards, inputs, nav bar |
| border | `#DFE5E1` | 1px card and input borders |
| forest | `#1F473A` | Hero cards, logo tile, active nav, headings accent |
| forestDark | `#14382C` | Hero gradient end |
| ink | `#10241D` | Welcome screen, FAB ("Raise new complaint", "New thread"), selected filter chip |
| action | `#1B8562` | Primary buttons ("Log in", "Pay ₹3,600 securely"), success |
| overdue | `#4F1513` → `#6A2A20` | "Overdue · pay today" card |
| danger | `#B83A2E` | Overdue amounts (₹6.2L), urgent tags, logout button |
| warning | `#D9C27A` | Progress bar against target, "over budget" pill |
| text / textMuted | `#1A2622` / `#626C66` | Body / secondary text |

Typography: bold geometric sans for titles (large page titles ~28px, "Welcome back, Priya!"), and **uppercase monospace eyebrow labels with wide letter-spacing** for section tags and codes ("RES-03 · RESIDENT", "DECEMBER 2026 · COLLECTIONS", "GRE000042"). Amounts are large and bold with the ₹ smaller.

Shape: cards 16px radius with a 1px border and no shadow; buttons 12px radius, 48px tall; inputs 10px radius, white fill; pills fully rounded.

## Shared components seen on every screen

1. **Top bar**: dark-green "AL" logo tile, screen title, role pill (dark pill: `ADMIN` or the resident's apartment code), notification bell with red count badge, initials avatar.
2. **Ad strip**: a slim white card under the top bar ("AD · MM Metro Movers · Flat shifting quote in 24 hours"), and often a second one at the bottom of the scroll ("Sparkle Clean Co."). This matches the locked "ad banners on every page" requirement.
3. **Hero card**: forest-green gradient card with an eyebrow label, a huge amount, a sub-line, a progress bar and a link ("Open collection report →").
4. **Stat tiles**: 2-column grid of white cards (label, big number, small caption, optional bar).
5. **Segmented tabs** (Flats / Residents, Tickets / Analytics, Show all / Urgent only) and **filter chips** (All / Paid / Pending / Overdue).
6. **Bottom nav**: 5 items, active item gets a pale-green rounded indicator.
7. **Dark pill FAB** for the main create action.

## Screen mapping (Canva → current Flutter on `fix/logic-audit`)

| Canva | Flutter file | Gap |
|---|---|---|
| AUTH-01 Log in | `auth/login_screen.dart` | Canva adds a dark 3D welcome header and Log in / Register tabs |
| AUTH-02 Register society | `auth/register/society_register_screen.dart` | Restyle only |
| AUTH-03/04 Admin / Resident invite | `auth/register/invite_screen.dart` | Restyle only |
| RES-01 Home | `resident/dashboard_screen.dart` | Canva shows overdue detail, apartment-code card, quick actions, next meeting RSVP, latest notices. **Current API returns only 4 numbers** |
| RES-02 My dues | `resident/dues/dues_screen.dart` | Canva uses a month table with filter chips |
| RES-03 Make payment | `resident/dues/bill_detail_screen.dart` | Canva has a "Pay part of the amount" toggle. Needs confirming the backend allows partial online payment |
| RES-04 My ledger | `resident/dues/ledger_screen.dart` | Canva has "Download ledger PDF". Not in Flutter |
| RES-05/06 Complaints | `helpdesk/new_complaint_screen.dart`, `complaints_screen.dart` | Restyle only |
| RES-07 Documents | documents screen | Restyle only |
| RES-08/09/10 Notices, Meetings, Discussions | `community/*_tab.dart` | Canva shows them as separate screens. **Canva says "Polls and elections are not part of the app", but polls were added back in Dec**: keep the Polls tab |
| ADM-01 Dashboard | `admin/admin_dashboard_screen.dart` | Canva has collection hero, trend chart, ageing donut, expenses vs budget, pending actions, quick actions. **Current API returns 5 numbers** |
| ADM-02 Flats & residents | `admin/people/flats_screen.dart` | Canva shows a colour-coded flat grid per block |
| ADM-03..05 Generate bills, Bill management, Record payment | `admin/billing/*` | Restyle; generate bills becomes a 3-step stepper |
| ADM-06 Expenses | `admin/accounting/expenses_screen.dart` | Over-budget warning banner |
| ADM-07/08 Ledger & journal, Reports | `admin/accounting/*` | XLSX / PDF buttons |
| ADM-09 Helpdesk | `admin/helpdesk/*` | Canva adds Analytics tab and Table / Kanban views |
| ADM-10 Late fees | `admin/settings/billing_settings_screen.dart` | Canva has a waiver log |
| ADM-11 Society settings | `admin/settings/billing_settings_screen.dart` | Restyle |
| SYS-01 Notifications, SYS-02 Audit log | existing | Restyle |
| SYS-03 Profile | **missing** | Flutter has only a popup with Sign out / Delete account. Canva has a profile with change password |

### Navigation differs

- Resident: Canva **Home / Dues / Ledger / Helpdesk / Alerts**; Flutter Home / Dues / Helpdesk / Community / Documents.
- Admin: Canva **Home / Residents / Billing / Ledger / Helpdesk**; Flutter Dashboard / Billing / Ledger / Helpdesk / More.

**Decided 2026-12-12: switch to the Canva tabs.** Done on the branch: resident Community and Documents open from Home tiles (same URLs); the admin "More" list opens from dashboard quick actions and an "All tools" button; `/resident/dues/ledger` and `/admin/more/flats` redirect to the new tabs. Accountants and auditors see a short "admins only" note on the Residents tab because the server refuses them `/admin/flats`.

## Not in the Flutter app at all

- **Ad banners**: required on every page, absent from all 85 Dart files. The React web app only has a grey "Advertisement Placeholder (728x90)". There is no ad source in the backend. Needs a decision: house ads served by our backend (what Canva mocks: local vendors) or an ad network such as AdMob.
- Profile screen with change password.
- Charts (collection trend, ageing donut). Needs a chart package (e.g. `fl_chart`) and new dashboard API fields.

## Proposed rollout

1. **Theme pass (done in the PR)**: new palette, card/button/input/chip/nav styling in `core/theme.dart`. Every screen picks it up; no behaviour change.
2. **Shared widgets**: top bar, ad strip, hero card, stat tile, eyebrow label. Apply to all screens. Ad strip needs the ad-source decision.
3. **Screen layouts that need no new data**: login, registration, dues table, complaints, notices, flats grid, helpdesk.
4. **Screens that need new API fields**: resident home and admin dashboard. Backend work first.
5. **New screens**: profile, ledger PDF, helpdesk analytics/kanban, late-fee waiver log.
