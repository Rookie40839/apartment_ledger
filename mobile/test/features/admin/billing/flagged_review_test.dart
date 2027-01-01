import 'package:apartment_ledger/core/paging.dart';
import 'dart:typed_data';

import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements BillingRepository {
  List<Payment> flagged = const [
    Payment(id: 'p9', billId: 'b1', amountPaise: 150000, status: 'FLAGGED', paymentMethod: 'CASH',
        paymentDate: '2026-12-10', aptCode: 'A-101', referenceId: 'R-77'),
  ];
  final confirmed = <String>[];
  final rejected = <(String, String)>[];

  @override
  Future<PageOf<Bill>> billPage(BillQuery query) async => PageOf.single(const []);
  @override
  Future<BillSummary> billSummary({String? month}) async => const BillSummary();
  /// The server leaves out the ones still waiting for the committee.
  @override
  Future<PageOf<Payment>> paymentPage(int page) async => PageOf.single([
        for (final p in [
        ...flagged,
        const Payment(id: 'p1', billId: 'b1', amountPaise: 150000, status: 'CONFIRMED', paymentDate: '2026-12-10', aptCode: 'A-101'),
        ])
          if (p.status != 'FLAGGED' && p.status != 'SUBMITTED') p,
      ]);
  @override
  Future<List<Payment>> flaggedPayments() async => flagged;
  @override
  Future<List<SubmittedPayment>> submittedPayments() async => const [];
  @override
  Future<ConfirmPreview> confirmPreview(String id) async => const ConfirmPreview();
  @override
  Future<void> confirmPayment(String id, ConfirmPreview shown) async {
    confirmed.add(id);
    flagged = const [];
  }

  @override
  Future<void> rejectPayment(String id, String note) async {
    rejected.add((id, note));
    flagged = const [];
  }

  @override
  Future<Uint8List> receipt(String paymentId) async => Uint8List(0);
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), billingRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: BillingScreen()),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Payments'));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('flagged payments are listed once, under Needs review', (tester) async {
    await _open(tester, AppRole.accountant);
    expect(find.text('Needs review (1)'), findsOneWidget);
    expect(find.textContaining('Ref R-77'), findsOneWidget);
    // The confirmed one is in the list below; the flagged one is not repeated there.
    expect(find.text('A-101 · ₹1,500.00'), findsNWidgets(2));
  });

  testWidgets('confirm asks first, then calls the server and the section goes away', (tester) async {
    final repo = await _open(tester, AppRole.admin);

    await tester.tap(find.widgetWithText(FilledButton, 'Confirm'));
    await tester.pumpAndSettle();
    expect(find.text('Confirm this payment?'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, 'Confirm').last);
    await tester.pumpAndSettle();

    expect(repo.confirmed, ['p9']);
    expect(find.textContaining('Needs review'), findsNothing);
  });

  testWidgets('reject needs a note; with one it is sent', (tester) async {
    final repo = await _open(tester, AppRole.superAdmin);

    await tester.tap(find.widgetWithText(TextButton, 'Reject'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Reject'));
    await tester.pumpAndSettle();
    expect(find.text('A note is required.'), findsOneWidget);
    expect(repo.rejected, isEmpty);

    await tester.tap(find.widgetWithText(TextButton, 'Reject'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).last, 'Entered twice');
    await tester.tap(find.widgetWithText(FilledButton, 'Reject'));
    await tester.pumpAndSettle();

    expect(repo.rejected, [('p9', 'Entered twice')]);
  });

  testWidgets('an auditor sees flagged payments but cannot act on them', (tester) async {
    await _open(tester, AppRole.auditor);
    expect(find.text('Needs review (1)'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, 'Confirm'), findsNothing);
    expect(find.widgetWithText(TextButton, 'Reject'), findsNothing);
  });
}
