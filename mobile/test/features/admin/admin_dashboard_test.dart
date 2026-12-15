import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/admin_dashboard_repository.dart';
import 'package:apartment_ledger/features/admin/admin_dashboard_screen.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:fl_chart/fl_chart.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/session_override.dart';

class _Repo implements AdminDashboardRepository {
  _Repo(this.d);
  final AdminDashboard d;
  @override
  Future<AdminDashboard> load() async => d;
}

const _empty = AdminDashboard(
    totalFlats: 1, activeResidents: 0, openComplaints: 0, totalOverdueAmount: 0, pendingApprovalCount: 0);

final _full = AdminDashboard.fromJson({
  'totalFlats': 120,
  'activeResidents': 118,
  'openComplaints': 9,
  'totalOverdueAmount': 62000000,
  'pendingApprovalCount': 1,
  'monthBilledPaise': 246000000,
  'monthCollectedPaise': 184000000,
  'flatsBehind': 17,
  'collectionTrend': [
    for (var i = 0; i < 6; i++)
      {'month': '2026-${(7 + i).toString().padLeft(2, '0')}-01', 'expectedPaise': 240000000, 'collectedPaise': 200000000},
  ],
  'ageing': {'days0to30': 30000000, 'days31to60': 15000000, 'days61to90': 10000000, 'days90plus': 7000000},
  'expensesThisMonthPaise': 34200000,
  'expensesLastMonthPaise': 30500000,
  'monthlyBudgetPaise': 30000000,
  'billsNotGenerated': 2,
  'unassignedComplaints': 1,
  'flaggedPayments': 0,
  'submittedPayments': 3,
});

class _Settings extends Fake implements SettingsRepository {
  _Settings(this.configured);
  final bool configured;
  @override
  Future<PaymentDetails> paymentDetails() async => PaymentDetails(configured: configured);
}

Future<void> _open(WidgetTester tester, AdminDashboard d, AppRole role, {bool canBePaid = true}) async {
  tester.view.physicalSize = const Size(900, 3200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final router = GoRouter(initialLocation: '/admin', routes: [
    GoRoute(path: '/admin', builder: (_, __) => const AdminDashboardScreen(), routes: [
      GoRoute(path: 'more', builder: (_, __) => const Text('TOOLS LIST')),
      GoRoute(path: 'more/payment-details', builder: (_, __) => const Text('PAYMENT DETAILS')),
      GoRoute(path: 'more/approvals', builder: (_, __) => const Text('APPROVALS')),
    ]),
    GoRoute(path: '/admin/billing', builder: (_, s) => Text('BILLING ${s.uri.query}')),
  ]);
  addTearDown(router.dispose);
  await tester.pumpWidget(ProviderScope(
    overrides: [
      adminDashboardRepositoryProvider.overrideWithValue(_Repo(d)),
      settingsRepositoryProvider.overrideWithValue(_Settings(canBePaid)),
      sessionOverride(role),
    ],
    child: MaterialApp.router(routerConfig: router),
  ));
  await tester.pumpAndSettle();
}

void main() {
  group('AdminDashboard.fromJson', () {
    test('reads the DS4 fields', () {
      expect(_full.monthCollectedPaise, 184000000);
      expect(_full.collectedShare, closeTo(0.748, 0.001));
      expect(_full.collectionTrend, hasLength(6));
      expect(_full.collectionTrend.first.month, DateTime(2026, 7));
      expect(_full.ageing.total, 62000000);
      expect(_full.monthlyBudgetPaise, 30000000);
      expect(_full.submittedPayments, 3);
      expect(_full.pendingActionCount, 2 + 1 + 3 + 0 + 1);
    });

    test('an older server leaves them empty, and no budget stays null', () {
      final d = AdminDashboard.fromJson({
        'totalFlats': 1, 'activeResidents': 0, 'openComplaints': 0, 'totalOverdueAmount': 0, 'pendingApprovalCount': 0,
      });
      expect(d.collectionTrend, isEmpty);
      expect(d.ageing.total, 0);
      expect(d.monthlyBudgetPaise, isNull);
      expect(d.collectedShare, isNull);
    });

    test('compact rupees', () {
      expect(compactRupees(246000000), '₹24.6L');
      expect(compactRupees(340000), '₹3.4K');
      expect(compactRupees(95000), '₹950');
      expect(compactRupees(1500000000), '₹1.5Cr');
    });
  });

  testWidgets('with data: hero, pending actions, both charts and the over-budget warning', (tester) async {
    await _open(tester, _full, AppRole.admin);
    expect(find.textContaining('COLLECTIONS'), findsOneWidget);
    expect(find.byWidgetPredicate((w) => w is AmountText && w.paise == 184000000), findsOneWidget);
    expect(find.text('of ₹24.6L'), findsOneWidget);
    expect(find.text('74% collected · 17 flats are behind'), findsOneWidget);
    expect(find.text('2 flats have no bill this month'), findsOneWidget);
    expect(find.text('1 unassigned complaint'), findsOneWidget);
    expect(find.textContaining('flagged payment'), findsNothing); // zero: not listed
    expect(find.text('1 registration waiting'), findsOneWidget);
    expect(find.byType(BarChart), findsOneWidget);
    expect(find.byType(PieChart), findsOneWidget);
    expect(find.text('Over budget this month.'), findsOneWidget);

    await tester.tap(find.text('1 registration waiting'));
    await tester.pumpAndSettle();
    expect(find.text('APPROVALS'), findsOneWidget);
  });

  testWidgets('no data: empty states, no charts, no sample numbers', (tester) async {
    await _open(tester, _empty, AppRole.admin);
    expect(find.text('No bills for this month yet.'), findsOneWidget);
    expect(find.text('Nothing needs your attention right now.'), findsOneWidget);
    expect(find.text('No bills in the last 6 months.'), findsOneWidget);
    expect(find.text('Nothing is overdue.'), findsOneWidget);
    expect(find.textContaining('No monthly budget is set'), findsOneWidget);
    expect(find.byType(BarChart), findsNothing);
    expect(find.byType(PieChart), findsNothing);
  });

  final expected = {
    AppRole.admin: ['Generate bills', 'Record payment', 'Record expense', 'Post notice', 'Manage residents', 'Audit log', 'All tools'],
    AppRole.accountant: ['Generate bills', 'Record payment', 'Record expense', 'Audit log', 'All tools'],
    AppRole.auditor: ['Audit log', 'All tools'],
  };
  const all = ['Generate bills', 'Record payment', 'Record expense', 'Post notice', 'Manage residents', 'Audit log', 'All tools'];
  for (final e in expected.entries) {
    testWidgets('${e.key.name} sees only the quick actions the role allows, and All tools opens the list', (tester) async {
      await _open(tester, _empty, e.key);
      for (final label in all) {
        expect(find.text(label), e.value.contains(label) ? findsOneWidget : findsNothing, reason: '${e.key.name}: $label');
      }
      await tester.tap(find.text('All tools'));
      await tester.pumpAndSettle();
      expect(find.text('TOOLS LIST'), findsOneWidget);
    });
  }

  testWidgets('payments to confirm open the Payments tab of Billing', (tester) async {
    await _open(tester, _full, AppRole.accountant);
    await tester.tap(find.text('Payments to confirm (3)'));
    await tester.pumpAndSettle();
    expect(find.text('BILLING tab=payments'), findsOneWidget);
  });

  testWidgets('without payment details an admin is warned and can add them; an accountant is told who can', (tester) async {
    await _open(tester, _empty, AppRole.admin);
    expect(find.text('Residents cannot pay yet'), findsNothing);

    await tester.pumpWidget(const SizedBox());
    await _open(tester, _empty, AppRole.accountant, canBePaid: false);
    expect(find.textContaining('Ask a society admin'), findsOneWidget);

    await tester.pumpWidget(const SizedBox());
    await _open(tester, _empty, AppRole.admin, canBePaid: false);
    await tester.tap(find.text('Residents cannot pay yet'));
    await tester.pumpAndSettle();
    expect(find.text('PAYMENT DETAILS'), findsOneWidget);
  });

  testWidgets('an auditor sees pending approvals but cannot open them', (tester) async {
    await _open(tester, _full, AppRole.auditor);
    expect(find.text('Society admins approve these'), findsOneWidget);
    await tester.tap(find.text('1 registration waiting'));
    await tester.pumpAndSettle();
    expect(find.text('APPROVALS'), findsNothing);
  });
}
