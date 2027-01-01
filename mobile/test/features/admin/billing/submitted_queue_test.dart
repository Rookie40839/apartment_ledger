import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements BillingRepository {
  List<SubmittedPayment> waiting = const [
    SubmittedPayment(id: 's1', amountPaise: 100000, aptCode: 'A-101', residentName: 'Asha Rao',
        bills: [SubmittedBill(billingMonth: '2026-12-01', amountPaise: 100000)],
        paymentMethod: 'UPI', utr: '412345678901', paymentDate: '2026-12-10', notes: 'Paid from GPay'),
  ];
  ApiError? failWith;
  bool listFails = false;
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
        for (final p in waiting) Payment(id: p.id, billId: 'b', amountPaise: p.amountPaise, status: 'SUBMITTED', aptCode: p.aptCode),
        const Payment(id: 'p1', billId: 'b1', amountPaise: 5000, status: 'CONFIRMED', paymentDate: '2026-12-10', aptCode: 'A-102'),
        ])
          if (p.status != 'FLAGGED' && p.status != 'SUBMITTED') p,
      ]);
  @override
  Future<List<Payment>> flaggedPayments() async => const [];
  @override
  Future<List<SubmittedPayment>> submittedPayments() async {
    if (listFails) throw const ApiError('The server had a problem.');
    return waiting;
  }

  Future<void> _handle(void Function() record) async {
    waiting = const []; // also when someone else got there first
    if (failWith != null) throw failWith!;
    record();
  }

  ConfirmPreview preview = const ConfirmPreview(paymentDate: '2026-12-10');
  ConfirmPreview? sent;
  @override
  Future<ConfirmPreview> confirmPreview(String id) async => preview;
  @override
  Future<void> confirmPayment(String id, ConfirmPreview shown) => _handle(() {
        confirmed.add(id);
        sent = shown;
      });
  @override
  Future<void> rejectPayment(String id, String note) => _handle(() => rejected.add((id, note)));
}

Future<void> _open(WidgetTester tester, AppRole role, _Repo repo) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), billingRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: BillingScreen(showPayments: true)),
  ));
  await tester.pumpAndSettle();
}

Future<void> _confirm(WidgetTester tester) async {
  await tester.tap(find.widgetWithText(FilledButton, 'Confirm'));
  await tester.pumpAndSettle();
  await tester.tap(find.widgetWithText(FilledButton, 'Confirm').last);
  await tester.pumpAndSettle();
}

Future<void> _reject(WidgetTester tester, String note) async {
  await tester.tap(find.widgetWithText(TextButton, 'Reject'));
  await tester.pumpAndSettle();
  await tester.enterText(find.byType(TextField).last, note);
  await tester.tap(find.widgetWithText(FilledButton, 'Reject'));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('lists each submitted payment once, with everything needed to find it', (tester) async {
    await _open(tester, AppRole.accountant, _Repo());
    expect(find.text('To confirm (1)'), findsOneWidget);
    expect(find.text('A-101 · ₹1,000.00'), findsOneWidget); // not repeated in the list below
    expect(find.text('Asha Rao · December 2026 bill'), findsOneWidget);
    expect(find.text('10 Dec 2026 · UPI'), findsOneWidget);
    expect(find.text('UTR 412345678901'), findsOneWidget);
    expect(find.text('Note: Paid from GPay'), findsOneWidget);
    expect(find.text('A-102 · ₹50.00'), findsOneWidget);
  });

  testWidgets('one transfer for several bills is one entry that lists them', (tester) async {
    final repo = _Repo()
      ..waiting = [
        SubmittedPayment.fromJson(const {
          'id': 's2', 'amountPaise': 150000, 'aptCode': 'A-101', 'residentName': 'Asha Rao',
          'allocations': [
            {'billingMonth': '2026-11-01', 'amountPaise': 50000},
            {'billingMonth': '2026-12-01', 'amountPaise': 100000},
          ],
        }),
      ];
    await _open(tester, AppRole.admin, repo);
    expect(find.text('To confirm (1)'), findsOneWidget);
    expect(find.text('Asha Rao · 2 bills'), findsOneWidget);
    expect(find.text('November 2026: ₹500.00'), findsOneWidget);
    expect(find.text('December 2026: ₹1,000.00'), findsOneWidget);
    await _confirm(tester);
    expect(repo.confirmed, ['s2']);
  });

  testWidgets('long-press copies the UTR', (tester) async {
    String? copied;
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, (call) async {
      if (call.method == 'Clipboard.setData') copied = (call.arguments as Map)['text'] as String;
      return null;
    });
    addTearDown(() => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, null));
    await _open(tester, AppRole.admin, _Repo());
    await tester.longPress(find.text('UTR 412345678901'));
    await tester.pumpAndSettle();
    expect(copied, '412345678901');
    expect(find.text('UTR copied.'), findsOneWidget);
  });

  testWidgets('an accountant confirms, and the section goes away', (tester) async {
    final repo = _Repo();
    await _open(tester, AppRole.accountant, repo);
    await _confirm(tester);
    expect(repo.confirmed, ['s1']);
    expect(find.textContaining('To confirm'), findsNothing);
  });

  testWidgets('reject needs a note of at most 500 characters', (tester) async {
    final repo = _Repo();
    await _open(tester, AppRole.admin, repo);
    await _reject(tester, '');
    expect(find.text('A note is required.'), findsOneWidget);
    ScaffoldMessenger.of(tester.element(find.byType(ListView).first)).clearSnackBars();
    await tester.pumpAndSettle();
    await _reject(tester, 'x' * 501);
    expect(find.text('Keep the note to 500 characters.'), findsOneWidget);
    expect(repo.rejected, isEmpty);
    await _reject(tester, 'Not in our statement');
    expect(repo.rejected, [('s1', 'Not in our statement')]);
  });

  testWidgets('409: shows the server message and reloads the list', (tester) async {
    final repo = _Repo()..failWith = const ApiError('Payment is CONFIRMED, not awaiting review', status: 409);
    await _open(tester, AppRole.admin, repo);
    await _confirm(tester);
    expect(find.text('Payment is CONFIRMED, not awaiting review'), findsOneWidget);
    expect(find.textContaining('To confirm'), findsNothing);
  });

  testWidgets('L1: a confirm that removes late fees says so, with the date to check', (tester) async {
    final repo = _Repo()..preview = const ConfirmPreview(paymentDate: '2026-12-10', lateFeeRemovedPaise: 5000);
    await _open(tester, AppRole.admin, repo);
    await tester.tap(find.widgetWithText(FilledButton, 'Confirm'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Confirming removes ₹50.00 of late fees charged after that date.', findRichText: true), findsOneWidget);
    expect(find.textContaining('Paid on 10 Dec 2026', findRichText: true), findsOneWidget);
    expect(find.text('Check this date on the bank statement.'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, 'Confirm').last);
    await tester.pumpAndSettle();
    expect(repo.confirmed, ['s1']);
    expect(repo.sent?.body, {'expectedLateFeeRemovedPaise': 5000, 'expectedCreditPaise': 0, 'expectedLateFeeAddedPaise': 0});
  });

  testWidgets('a confirm that removes nothing does not mention late fees', (tester) async {
    await _open(tester, AppRole.admin, _Repo());
    await tester.tap(find.widgetWithText(FilledButton, 'Confirm'));
    await tester.pumpAndSettle();
    expect(find.textContaining('late fees', findRichText: true), findsNothing);
  });

  testWidgets('an auditor sees the queue but cannot act on it', (tester) async {
    await _open(tester, AppRole.auditor, _Repo());
    expect(find.text('To confirm (1)'), findsOneWidget);
    expect(find.text('Waiting for confirmation'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, 'Confirm'), findsNothing);
    expect(find.widgetWithText(TextButton, 'Reject'), findsNothing);
  });

  testWidgets('a queue that fails to load says so', (tester) async {
    await _open(tester, AppRole.admin, _Repo()..listFails = true);
    expect(find.text('Could not load the payments to confirm.'), findsOneWidget);
  });
}
