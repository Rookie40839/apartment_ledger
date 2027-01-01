import 'dart:convert';
import 'dart:typed_data';

import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/expenses_screen.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_repository.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_screen.dart';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/session_override.dart';

/// Answers like the server would for a society with 120 bills, 70 payments, 60 expenses and 55 complaints.
class _Server implements HttpClientAdapter {
  final asked = <String>[];
  bool failBills = false;

  @override
  void close({bool force = false}) {}

  Map<String, dynamic> _page(RequestOptions o, int total, Map<String, dynamic> Function(int) row, [Map<String, dynamic> more = const {}]) {
    final page = o.queryParameters['page'] as int;
    return {
      'items': [for (var i = page * 50; i < total && i < (page + 1) * 50; i++) row(i + 1)],
      'page': page, 'size': 50, 'total': total, ...more,
    };
  }

  @override
  Future<ResponseBody> fetch(RequestOptions o, Stream<Uint8List>? body, Future<void>? cancel) async {
    asked.add('${o.path.split('/').skip(2).join('/')} ${o.queryParameters}');
    final Object? answer = switch (o.path) {
      '/admin/accounting/bills/page' when failBills => null,
      '/admin/accounting/bills/page' => _page(o, o.queryParameters['q'] == null ? 120 : 1, (n) => {
            'id': 'b$n', 'billingMonth': '2026-12-01', 'baseAmountPaise': 1000, 'lateFeePaise': 0, 'totalPaise': 1000,
            'amountPaidPaise': 0, 'status': 'PENDING', 'dueDate': '2026-12-10', 'aptCode': 'SUN$n',
          }),
      '/admin/accounting/bills/summary' => {
          'count': 120, 'billedPaise': 12000000, 'collectedPaise': 7000000, 'duePaise': 5000000, 'overduePaise': 2000000,
          'months': ['2026-12-01', '2026-11-01'],
        },
      '/admin/accounting/payments/page' => _page(o, 70, (n) =>
          {'id': 'p$n', 'billId': 'b', 'amountPaise': 500, 'status': 'CONFIRMED', 'paymentMethod': 'UPI', 'aptCode': 'PAY$n'}),
      '/admin/accounting/expenses/page' => _page(o, 60, (n) => {
            'id': 'e$n', 'categoryId': 'c', 'expenseDate': '2026-12-01', 'amountPaise': 100, 'deleted': false, 'vendor': 'Vendor $n',
          }, {'totalPaise': 987600}),
      '/admin/helpdesk/complaints/page' => _page(o, 55, (n) =>
          {'id': 'k$n', 'title': 'Leak $n', 'status': 'OPEN', 'createdAt': '2026-12-01T10:00:00Z', 'aptCode': 'HLP$n'}),
      '/admin/helpdesk/complaints/k1' =>
        {'id': 'k1', 'title': 'Leak 1', 'status': 'OPEN', 'createdAt': '2026-12-01T10:00:00Z', 'aptCode': 'HLP1'},
      '/admin/helpdesk/analytics' => {
          'totalComplaints': 55, 'openComplaints': 31, 'inProgressComplaints': 13, 'resolvedComplaints': 11, 'closedComplaints': 0,
          'openComplaintsByCategory': <String, int>{}, 'averageResolutionTimeHours': 48.0,
        },
      _ => const <Object>[],
    };
    return ResponseBody.fromString(jsonEncode(answer ?? {'message': 'Try later.'}), answer == null ? 400 : 200,
        headers: {Headers.contentTypeHeader: [Headers.jsonContentType]});
  }
}

Future<_Server> _open(WidgetTester tester, Widget screen, [_Server? server]) async {
  tester.view.physicalSize = const Size(900, 9000); // tall enough for a page of 50
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final s = server ?? _Server();
  final dio = Dio()..httpClientAdapter = s;
  await tester.pumpWidget(ProviderScope(
    overrides: [
      sessionOverride(AppRole.auditor),
      billingRepositoryProvider.overrideWithValue(DioBillingRepository(dio)),
      accountingRepositoryProvider.overrideWithValue(DioAccountingRepository(dio)),
      adminHelpdeskRepositoryProvider.overrideWithValue(DioAdminHelpdeskRepository(dio)),
    ],
    child: MaterialApp(home: screen),
  ));
  await tester.pumpAndSettle();
  return s;
}

void main() {
  testWidgets('bills come a page at a time, and a new filter starts at the first page', (tester) async {
    final server = await _open(tester, const BillingScreen());
    expect(find.text('SUN50'), findsOneWidget);
    expect(find.text('SUN51'), findsNothing);
    expect(find.text('1 to 50 of 120'), findsOneWidget);

    await tester.tap(find.byTooltip('Next page'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Next page'));
    await tester.pumpAndSettle();
    expect(find.text('101 to 120 of 120'), findsOneWidget);
    expect(find.text('SUN120'), findsOneWidget);
    expect(tester.widget<IconButton>(find.widgetWithIcon(IconButton, Icons.chevron_right)).onPressed, isNull);

    await tester.tap(find.text('Overdue').last);
    await tester.pumpAndSettle();
    expect(server.asked.last, 'accounting/bills/page {filter: OVERDUE, page: 0}');
    await tester.tap(find.text('All months'));
    await tester.pumpAndSettle();
    await tester.tap(find.textContaining('Nov').last);
    await tester.pumpAndSettle();
    expect(server.asked, contains('accounting/bills/page {filter: OVERDUE, month: 2026-11, page: 0}'));
    expect(server.asked, contains('accounting/bills/summary {month: 2026-11}'));
  });

  testWidgets('typing a code asks once, when the typing stops, and keeps what was typed', (tester) async {
    final server = await _open(tester, const BillingScreen());
    final before = server.asked.length;
    for (final text in ['S', 'SU', 'SUN1']) {
      await tester.enterText(find.byType(TextField), text);
      await tester.pump(const Duration(milliseconds: 100));
    }
    await tester.pumpAndSettle(const Duration(milliseconds: 400));
    expect(server.asked.skip(before), ['accounting/bills/page {filter: ALL, q: SUN1, page: 0}']);
    expect(find.text('SUN1'), findsNWidgets(2)); // the field and the one bill
  });

  testWidgets('when the bills do not load, the screen says so and Retry brings them', (tester) async {
    final server = _Server()..failBills = true;
    await _open(tester, const BillingScreen(), server);
    expect(find.text('Try later.'), findsOneWidget);
    server.failBills = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('SUN1'), findsOneWidget);
  });

  testWidgets('payments: decided ones only, a page at a time', (tester) async {
    final server = await _open(tester, const BillingScreen(showPayments: true));
    expect(server.asked, contains('accounting/payments/page {decidedOnly: true, page: 0}'));
    await tester.tap(find.byTooltip('Next page'));
    await tester.pumpAndSettle();
    expect(find.text('51 to 70 of 70'), findsOneWidget);
  });

  testWidgets('expenses: the total is of every page', (tester) async {
    await _open(tester, const ExpensesScreen());
    expect(find.text('1 to 50 of 60'), findsOneWidget);
    expect(find.textContaining('9,876'), findsOneWidget);
    await tester.tap(find.byTooltip('Next page'));
    await tester.pumpAndSettle();
    expect(find.text('Vendor 60'), findsOneWidget);
    expect(find.textContaining('9,876'), findsOneWidget);
  });

  testWidgets('complaints: counts are of all of them, and one opens by its id', (tester) async {
    final server = await _open(tester, const AdminHelpdeskScreen());
    for (final n in ['31', '13', '11']) {
      expect(find.text(n), findsOneWidget);
    }
    await tester.tap(find.text('In progress').last);
    await tester.pumpAndSettle();
    expect(server.asked.last, 'helpdesk/complaints/page {status: IN_PROGRESS, page: 0}');
    await tester.tap(find.text('Leak 1'));
    await tester.pumpAndSettle();
    expect(server.asked.any((a) => a.startsWith('helpdesk/complaints/k1 ')), isTrue);
  });
}
