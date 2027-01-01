import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../features/auth/account_status_screen.dart';
import '../features/auth/forgot_password_screen.dart';
import '../features/auth/login_screen.dart';
import '../features/auth/register/invite_screen.dart';
import '../features/auth/register/society_register_screen.dart';
import '../features/auth/session_provider.dart';
import '../features/admin/admin_dashboard_screen.dart';
import '../features/admin/admin_shell.dart';
import '../features/admin/approvals/approvals_screen.dart';
import '../features/admin/accounting/expenses_screen.dart';
import '../features/admin/accounting/ledger_hub_screen.dart';
import '../features/admin/billing/billing_screen.dart';
import '../features/admin/helpdesk/admin_complaint_screen.dart';
import '../features/admin/helpdesk/admin_helpdesk_screen.dart';
import '../features/admin/more_screen.dart';
import '../features/admin/people/residents_tab.dart';
import '../features/admin/people/invites_screen.dart';
import '../features/admin/settings/audit_log_screen.dart';
import '../features/admin/settings/billing_settings_screen.dart';
import '../features/admin/settings/payment_details_screen.dart';
import '../features/account/change_password_screen.dart';
import '../features/account/delete_account_screen.dart';
import '../features/account/profile_screen.dart';
import '../features/notifications/notifications_screen.dart';
import '../features/resident/dashboard_screen.dart';
import '../features/resident/resident_shell.dart';
import '../features/resident/dues/bill_detail_screen.dart';
import '../features/resident/dues/dues_screen.dart';
import '../features/resident/dues/ledger_screen.dart';
import '../features/helpdesk/complaint_detail_screen.dart';
import '../features/helpdesk/complaints_screen.dart';
import '../features/helpdesk/new_complaint_screen.dart';
import '../features/community/community_screen.dart';
import '../features/documents/documents_screen.dart';
import '../features/splash_screen.dart';
import '../features/update/update_screens.dart';
import 'push.dart';
import 'version_check.dart';

/// V7: the screen for a notification's `link`. The server writes these paths; null means there is no
/// screen for it, and the notification is then only marked read. When the server sends a new link,
/// add it here and in frontend/src/services/notificationLinks.ts.
String? routeForLink(String? link) {
  final uri = Uri.tryParse(link ?? '');
  if (uri == null || uri.hasScheme || uri.hasAuthority) return null;
  return switch (uri.pathSegments) {
    ['resident', 'bills', final id] || ['resident', 'dues', 'bill', final id] => '/resident/dues/bill/${Uri.encodeComponent(id)}',
    ['resident', 'dues'] || ['resident', 'payments', ...] => '/resident/dues', // receipts open from Dues
    ['resident', 'helpdesk'] => '/resident/helpdesk',
    ['resident', 'helpdesk', final id] => '/resident/helpdesk/c/${Uri.encodeComponent(id)}',
    ['community', 'meetings', ...] => '/resident/community?tab=meetings',
    ['community', 'polls', ...] => '/resident/community?tab=polls',
    ['resident', 'community'] || ['community', ...] => '/resident/community',
    ['admin'] => '/admin',
    ['admin', 'ledger'] || ['admin', 'accounting', 'advances'] => '/admin/ledger', // advances open from Ledger
    ['admin', 'accounting', 'payments', 'submitted'] => '/admin/billing?tab=payments',
    ['admin', 'helpdesk'] => '/admin/helpdesk',
    ['admin', 'helpdesk', final id] => '/admin/helpdesk/c/${Uri.encodeComponent(id)}',
    ['admin', 'approvals'] => '/admin/more/approvals',
    ['admin', 'community', 'discussions'] => '/admin/more/community?tab=discussions', // a reported post
    _ => null,
  };
}

/// DS3: old paths and where they live now, so notification and bookmarked links still open.
const legacyRedirects = {
  '/resident/dues/ledger': '/resident/ledger',
  '/resident/notifications': '/resident/alerts',
  '/admin/more/flats': '/admin/residents',
};

const _publicPaths = {'/login', '/forgot', '/account-status'};

/// Screens a signed-out user may open: login, password reset and everything under /register.
bool isPublicPath(String location) =>
    _publicPaths.contains(location) || location == '/register' || location.startsWith('/register/');

/// Decides where [location] should go for the current session and version check. Null means stay.
/// The version check runs first: while it loads everything waits on the splash, and a
/// required update holds every path on /update. Its failures never block (see [versionCheckProvider]).
String? redirectFor(
  AsyncValue<Session?> session,
  String location, [
  AsyncValue<VersionCheck> version = const AsyncData(VersionCheck.ok),
]) {
  if (version.isLoading && !version.hasValue) return location == '/' ? null : '/';
  if (version.valueOrNull?.status == VersionStatus.updateRequired) {
    return location == '/update' ? null : '/update';
  }
  if (session.isLoading && !session.hasValue) return location == '/' ? null : '/';
  final s = session.valueOrNull;
  if (s == null) return isPublicPath(location) ? null : '/login';
  final home = s.role.homePath;
  if (location == home || location.startsWith('$home/')) return null;
  return home; // splash, login pages, and the other role's area all land on home
}

final routerProvider = Provider<GoRouter>((ref) {
  final refresh = ValueNotifier<int>(0);
  ref.listen(sessionProvider, (_, __) => refresh.value++);
  ref.listen(versionCheckProvider, (_, __) => refresh.value++);
  final router = GoRouter(
    initialLocation: '/',
    refreshListenable: refresh,
    redirect: (context, state) =>
        redirectFor(ref.read(sessionProvider), state.matchedLocation, ref.read(versionCheckProvider)),
    routes: [
      GoRoute(path: '/', builder: (_, __) => const SplashScreen()),
      GoRoute(path: '/update', builder: (_, __) => const UpdateRequiredScreen()),
      GoRoute(path: '/login', builder: (_, __) => const LoginScreen()),
      GoRoute(path: '/forgot', builder: (_, __) => const ForgotPasswordScreen()),
      GoRoute(
        path: '/account-status',
        builder: (_, s) => AccountStatusScreen(code: s.uri.queryParameters['code']),
      ),
      GoRoute(path: '/register', redirect: (_, __) => '/register/invite'),
      GoRoute(path: '/register/society', builder: (_, __) => const SocietyRegisterScreen()),
      // /register/resident and /register/admin are the paths of the web invite links.
      for (final p in ['/register/invite', '/register/resident', '/register/admin'])
        GoRoute(
          path: p,
          builder: (_, s) => InviteScreen(initialCode: s.uri.queryParameters['token']),
        ),
      // DS3: paths that moved when the bottom tabs changed. Old links keep working.
      for (final e in legacyRedirects.entries) GoRoute(path: e.key, redirect: (_, __) => e.value),
      StatefulShellRoute.indexedStack(
        builder: (_, state, shell) => ResidentShell(shell: shell, location: state.uri.toString()),
        branches: [
          StatefulShellBranch(routes: [
            GoRoute(
              path: '/resident',
              builder: (_, __) => const ResidentDashboardScreen(),
              routes: [
                // Community and Documents open from Home tiles; their URLs did not change.
                GoRoute(path: 'community', builder: (_, s) => CommunityScreen(tab: s.uri.queryParameters['tab'])),
                GoRoute(path: 'documents', builder: (_, __) => const DocumentsScreen()),
                GoRoute(path: 'profile', builder: (_, __) => const ProfileScreen(home: '/resident')),
                GoRoute(path: 'delete-account', builder: (_, __) => const DeleteAccountScreen()),
                GoRoute(path: 'change-password', builder: (_, __) => const ChangePasswordScreen()),
              ],
            ),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(
              path: '/resident/dues',
              builder: (_, __) => const DuesScreen(),
              routes: [
                GoRoute(path: 'bill/:id', builder: (_, s) => BillDetailScreen(billId: s.pathParameters['id']!)),
              ],
            ),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(path: '/resident/ledger', builder: (_, __) => const LedgerScreen()),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(
              path: '/resident/helpdesk',
              builder: (_, __) => const ComplaintsScreen(),
              routes: [
                GoRoute(path: 'new', builder: (_, __) => const NewComplaintScreen()),
                GoRoute(path: 'c/:id', builder: (_, s) => ComplaintDetailScreen(complaintId: s.pathParameters['id']!)),
              ],
            ),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(path: '/resident/alerts', builder: (_, __) => const NotificationsScreen()),
          ]),
        ],
      ),
      StatefulShellRoute.indexedStack(
        builder: (_, state, shell) => AdminShell(shell: shell, location: state.uri.toString()),
        branches: [
          StatefulShellBranch(routes: [
            GoRoute(
              path: '/admin',
              builder: (_, __) => const AdminDashboardScreen(),
              routes: [
                GoRoute(path: 'notifications', builder: (_, __) => const NotificationsScreen()),
                GoRoute(path: 'profile', builder: (_, __) => const ProfileScreen(home: '/admin')),
                GoRoute(path: 'delete-account', builder: (_, __) => const DeleteAccountScreen()),
                GoRoute(path: 'change-password', builder: (_, __) => const ChangePasswordScreen()),
                // "All tools" on Home; the /admin/more/... URLs did not change.
                GoRoute(
                  path: 'more',
                  builder: (_, __) => const MoreScreen(),
                  routes: [
                    GoRoute(path: 'expenses', builder: (_, __) => const ExpensesScreen()),
                    GoRoute(path: 'invites', builder: (_, __) => const InvitesScreen()),
                    GoRoute(path: 'community', builder: (_, s) => CommunityScreen(tab: s.uri.queryParameters['tab'])),
                    GoRoute(path: 'documents', builder: (_, __) => const DocumentsScreen()),
                    GoRoute(path: 'settings', builder: (_, __) => const BillingSettingsScreen()),
                    GoRoute(path: 'payment-details', builder: (_, __) => const PaymentDetailsScreen()),
                    GoRoute(path: 'audit', builder: (_, __) => const AuditLogScreen()),
                    GoRoute(path: 'approvals', builder: (_, __) => const ApprovalsScreen()),
                  ],
                ),
              ],
            ),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(path: '/admin/residents', builder: (_, __) => const ResidentsTab()),
          ]),
          StatefulShellBranch(routes: [
            // ?tab=payments opens the Payments tab, where submitted payments wait.
            GoRoute(
              path: '/admin/billing',
              builder: (_, s) => BillingScreen(showPayments: s.uri.queryParameters['tab'] == 'payments'),
            ),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(path: '/admin/ledger', builder: (_, __) => const LedgerHubScreen()),
          ]),
          StatefulShellBranch(routes: [
            GoRoute(
              path: '/admin/helpdesk',
              builder: (_, __) => const AdminHelpdeskScreen(),
              routes: [
                GoRoute(path: 'c/:id', builder: (_, s) => AdminComplaintScreen(complaintId: s.pathParameters['id']!)),
              ],
            ),
          ]),
        ],
      ),
    ],
  );
  // A tapped push may start the app, so its link waits until the splash is over and someone is signed in.
  void openPushLink() {
    final link = ref.read(pushLinkProvider);
    final session = ref.read(sessionProvider);
    final version = ref.read(versionCheckProvider).valueOrNull;
    if (link == null || session.isLoading || version == null) return;
    ref.read(pushLinkProvider.notifier).state = null;
    final route = routeForLink(link);
    if (route == null || session.valueOrNull == null || version.status == VersionStatus.updateRequired) return;
    router.go(route);
  }

  ref.listen(pushLinkProvider, (_, __) => Future.microtask(openPushLink));
  ref.listen(sessionProvider, (_, __) => Future.microtask(openPushLink));
  ref.listen(versionCheckProvider, (_, __) => Future.microtask(openPushLink));
  ref.onDispose(() {
    router.dispose();
    refresh.dispose();
  });
  return router;
});
