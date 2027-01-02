import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/admin/billing/record_payment_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements BillingRepository {
  final sent = <(String, String?)>[];

  @override
  Future<ConfirmPreview> offlinePreview({required String billId, required int amountPaise, required String paymentDate}) async =>
      ConfirmPreview.fromJson(const {'lateFeeRemovedPaise': 0});
  @override
  Future<void> recordOffline({
    required String billId,
    required int amountPaise,
    required String method,
    required String paymentDate,
    String? referenceId,
    String? notes,
    ConfirmPreview? shown,
  }) async =>
      sent.add((method, referenceId));
  @override
  Future<PageOf<Bill>> billPage(BillQuery query) async => PageOf.single(const []);
  @override
  Future<BillSummary> billSummary({String? month}) async => const BillSummary(count: 0, months: []);
  @override
  Future<PageOf<Payment>> paymentPage(int page) async => PageOf.single(const []);
  @override
  Future<List<Payment>> flaggedPayments() async => const [];
  @override
  Future<List<SubmittedPayment>> submittedPayments() async => const [];
}

final _bill = Bill.fromJson(const {
  'id': 'b1', 'billingMonth': '2026-10-01', 'baseAmountPaise': 100000, 'totalPaise': 100000,
  'amountPaidPaise': 0, 'status': 'PENDING', 'dueDate': '2026-10-10', 'aptCode': 'A-101',
});

const _reference = Key('reference');

Future<void> _choose(WidgetTester tester, String from, String to) async {
  await tester.ensureVisible(find.text(from));
  await tester.tap(find.text(from));
  await tester.pumpAndSettle();
  await tester.tap(find.text(to).last);
  await tester.pumpAndSettle();
}

Future<void> _save(WidgetTester tester) async {
  final button = find.widgetWithText(FilledButton, 'Record payment');
  await tester.ensureVisible(button);
  await tester.pumpAndSettle();
  await tester.tap(button);
  await tester.pumpAndSettle();
}

Future<_Repo> _open(WidgetTester tester, Widget home) async {
  tester.view.physicalSize = const Size(1000, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(AppRole.admin), billingRepositoryProvider.overrideWithValue(repo)],
    child: MaterialApp(home: home),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('cash has no reference field, and one typed for UPI is not sent with cash', (tester) async {
    final repo = await _open(tester, RecordPaymentScreen(bill: _bill));
    expect(find.byKey(_reference), findsNothing);

    await _choose(tester, 'Cash', 'UPI');
    await tester.enterText(find.byKey(_reference), '412345678901');
    await _choose(tester, 'UPI', 'Cash');
    expect(find.byKey(_reference), findsNothing);
    await _save(tester);
    expect(repo.sent, [('CASH', null)]);
  });

  testWidgets('UPI still sends its reference', (tester) async {
    final repo = await _open(tester, RecordPaymentScreen(bill: _bill));
    await _choose(tester, 'Cash', 'UPI');
    await tester.enterText(find.byKey(_reference), '412345678901');
    await _save(tester);
    expect(repo.sent, [('UPI', '412345678901')]);
  });

  testWidgets('a society without bills is told to generate them first', (tester) async {
    await _open(tester, const BillingScreen());
    expect(find.textContaining('generate bills first'), findsOneWidget);
  });
}
