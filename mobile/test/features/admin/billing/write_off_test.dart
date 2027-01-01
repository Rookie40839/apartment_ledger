import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

Bill _bill({int writtenOff = 0, String status = 'OVERDUE'}) => Bill.fromJson({
      'id': 'b1', 'billingMonth': '2026-10-01', 'baseAmountPaise': 100000, 'lateFeePaise': 0, 'totalPaise': 100000,
      'amountPaidPaise': 25000, 'writtenOffPaise': writtenOff, 'status': status, 'dueDate': '2026-10-10', 'aptCode': 'A-101',
    });

class _Repo extends Fake implements BillingRepository {
  _Repo(this.bill);
  final Bill bill;
  final done = <Object>[];

  @override
  Future<PageOf<Bill>> billPage(BillQuery query) async => PageOf.single([bill]);
  @override
  Future<BillSummary> billSummary({String? month}) async => const BillSummary(count: 1, months: ['2026-10-01']);
  @override
  Future<PageOf<Payment>> paymentPage(int page) async => PageOf.single(const []);
  @override
  Future<List<Payment>> flaggedPayments() async => const [];
  @override
  Future<List<SubmittedPayment>> submittedPayments() async => const [];
  @override
  Future<List<BillWriteOff>> writeOffs() async =>
      const [BillWriteOff(billId: 'b1', amountPaise: 75000, reason: 'Flat sold', by: 'Asha Rao')];
  @override
  Future<void> writeOff(String billId, int amountPaise, String reason) async => done.add((billId, amountPaise, reason));
  @override
  Future<void> reverseWriteOff(String billId, String reason) async => done.add((billId, reason));
}

/// The dialog's fields; the screen behind it has a search box.
final _field = find.descendant(of: find.byType(AlertDialog), matching: find.byType(TextField));

Future<_Repo> _open(WidgetTester tester, AppRole role, Bill bill) async {
  final repo = _Repo(bill);
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), billingRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: BillingScreen()),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.text('All'));
  await tester.pumpAndSettle();
  await tester.tap(find.textContaining('A-101'));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  test('what is written off is no longer owed', () {
    expect(_bill(writtenOff: 30000).outstandingPaise, 45000);
    final gone = _bill(writtenOff: 75000, status: 'WRITTEN_OFF');
    expect(gone.isPayable, isFalse);
    expect(gone.isPaid, isFalse);
  });

  testWidgets('an admin writes off part of a bill with a reason', (tester) async {
    final repo = await _open(tester, AppRole.admin, _bill());
    await tester.tap(find.text('Write off'));
    await tester.pumpAndSettle();
    expect(find.text('750.00'), findsOneWidget); // all that is owed, to start with
    await tester.enterText(_field.at(0), '500.50');
    await tester.enterText(_field.at(1), 'Settled with the owner');
    await tester.tap(find.widgetWithText(FilledButton, 'Write off'));
    await tester.pumpAndSettle();
    expect(repo.done, [('b1', 50050, 'Settled with the owner')]);
  });

  testWidgets('more than the bill owes is never sent', (tester) async {
    final repo = await _open(tester, AppRole.admin, _bill());
    await tester.tap(find.text('Write off'));
    await tester.pumpAndSettle();
    await tester.enterText(_field.at(0), '750.01');
    await tester.enterText(_field.at(1), 'x');
    await tester.tap(find.widgetWithText(FilledButton, 'Write off'));
    await tester.pumpAndSettle();
    expect(repo.done, isEmpty);
    expect(find.textContaining('Enter an amount up to'), findsOneWidget);
  });

  testWidgets('a written-off bill says who did it and can be undone', (tester) async {
    final repo = await _open(tester, AppRole.superAdmin, _bill(writtenOff: 75000, status: 'WRITTEN_OFF'));
    expect(find.textContaining('by Asha Rao: Flat sold'), findsOneWidget);
    expect(find.text('Void bill'), findsNothing);
    await tester.tap(find.text('Undo write-off'));
    await tester.pumpAndSettle();
    await tester.enterText(_field, 'Owner paid');
    await tester.tap(find.widgetWithText(FilledButton, 'Undo'));
    await tester.pumpAndSettle();
    expect(repo.done, [('b1', 'Owner paid')]);
  });

  testWidgets('an accountant is not offered a write-off', (tester) async {
    await _open(tester, AppRole.accountant, _bill());
    expect(find.text('Record payment'), findsOneWidget);
    expect(find.text('Write off'), findsNothing);
  });
}
