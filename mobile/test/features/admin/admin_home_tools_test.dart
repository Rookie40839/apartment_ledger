import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/admin_dashboard_repository.dart';
import 'package:apartment_ledger/features/admin/admin_dashboard_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/session_override.dart';

class _Repo implements AdminDashboardRepository {
  @override
  Future<AdminDashboard> load() async => const AdminDashboard(
      totalFlats: 10, activeResidents: 8, openComplaints: 1, totalOverdueAmount: 0, pendingApprovalCount: 0);
}

/// DS3: the admin More tab is gone, so Home must still reach every tool.
void main() {
  for (final role in [AppRole.admin, AppRole.accountant, AppRole.auditor]) {
    testWidgets('${role.name}: All tools on Home opens the tools list', (tester) async {
      tester.view.physicalSize = const Size(800, 2000);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final router = GoRouter(initialLocation: '/admin', routes: [
        GoRoute(path: '/admin', builder: (_, __) => const AdminDashboardScreen(), routes: [
          GoRoute(path: 'more', builder: (_, __) => const Text('TOOLS LIST')),
          GoRoute(path: 'more/expenses', builder: (_, __) => const Text('EXPENSES')),
        ]),
      ]);
      addTearDown(router.dispose);
      await tester.pumpWidget(ProviderScope(
        overrides: [adminDashboardRepositoryProvider.overrideWithValue(_Repo()), sessionOverride(role)],
        child: MaterialApp.router(routerConfig: router),
      ));
      await tester.pumpAndSettle();

      for (final label in ['Expenses', 'Community', 'Audit log', 'All tools']) {
        expect(find.text(label), findsOneWidget, reason: label);
      }
      await tester.tap(find.text('All tools'));
      await tester.pumpAndSettle();
      expect(find.text('TOOLS LIST'), findsOneWidget);
    });
  }
}
