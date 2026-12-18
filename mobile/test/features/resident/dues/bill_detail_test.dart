import 'dart:async';

import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dues/bill_detail_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/pay_to_society_card.dart';
import 'package:apartment_ledger/features/resident/dues/submit_payment_screen.dart';
import 'package:apartment_ledger/features/resident/dues/utr_payment.dart';
import 'package:apartment_ledger/shared/ad_strip.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

const _upi = SocietyPaymentDetails(
    configured: true, payeeName: 'Green Park CHS', upiVpa: 'greenpark@okaxis',
    upiLink: 'upi://pay?pa=greenpark@okaxis&am=3600.00', payablePaise: 360000);
const _bank = SocietyPaymentDetails(
    configured: true, bankAccountName: 'Green Park', bankAccountNumber: '123456789012', ifsc: 'HDFC0001234',
    bankName: 'HDFC Bank', payablePaise: 360000);

// The current month, so today is always an accepted payment date.
final _month = DateFormat('yyyy-MM-01').format(indiaToday());
final _unpaid = Bill(id: 'b1', billingMonth: _month, baseAmountPaise: 350000, lateFeePaise: 10000,
    totalPaise: 360000, amountPaidPaise: 0, status: 'OVERDUE', dueDate: _month);
const _paid = Bill(id: 'b2', billingMonth: '2026-11-01', baseAmountPaise: 350000, lateFeePaise: 0,
    totalPaise: 350000, amountPaidPaise: 350000, status: 'PAID', dueDate: '2026-11-10');

Payment _payment(String status, {String? note, String id = 'p1', int amount = 100000, DateTime? reviewedAt}) => Payment(
    id: id, billId: 'b1', amountPaise: amount, status: status, paymentMethod: 'UPI', referenceId: '412345678901',
    submittedAt: DateTime(2026, 5, 1), reviewNote: note, reviewedAt: reviewedAt);

class _Repo extends Fake implements DuesRepository {
  _Repo({this.details = _upi, List<Payment>? payments}) : paymentList = payments ?? [];
  SocietyPaymentDetails details;
  List<Payment> paymentList;
  ApiError? failWith;
  Completer<void>? hold;
  final sent = <Map<String, Object?>>[];
  int billCalls = 0;

  @override
  Future<List<Bill>> bills() async {
    billCalls++;
    return [_unpaid, _paid];
  }

  @override
  Future<List<Payment>> payments() async => paymentList;
  @override
  Future<SocietyPaymentDetails> paymentDetails(String billId) async => details;
  @override
  Future<void> submitPayment({required List<Allocation> allocations, required String method,
      required String utr, required String paymentDate, String? note, int extraPaise = 0}) async {
    final (:billId, :amountPaise) = allocations.single;
    sent.add({'billId': billId, 'amountPaise': amountPaise, 'method': method, 'utr': utr, 'date': paymentDate, 'note': note});
    await hold?.future;
    if (failWith != null) throw failWith!;
    final p = _payment('SUBMITTED', amount: amountPaise);
    paymentList = [...paymentList, p];
    details = SocietyPaymentDetails(configured: true, upiVpa: details.upiVpa, payablePaise: details.payablePaise - amountPaise);
  }
}

Future<void> _open(WidgetTester tester, String id, {_Repo? repo, List<Override> overrides = const []}) async {
  tester.view.physicalSize = const Size(800, 2000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [duesRepositoryProvider.overrideWithValue(repo ?? _Repo()), ...overrides],
    child: MaterialApp(home: BillDetailScreen(billId: id)),
  ));
  await tester.pumpAndSettle();
}

Finder _amount(int paise) => find.byWidgetPredicate((w) => w is AmountText && w.paise == paise);
Finder _field(String label) => find.widgetWithText(TextField, label);
const _enterUtr = 'I have paid: enter UTR';

Future<void> _openForm(WidgetTester tester) async {
  await tester.tap(find.text(_enterUtr));
  await tester.pumpAndSettle();
}

Future<void> _submit(WidgetTester tester) async {
  await tester.tap(find.widgetWithText(FilledButton, 'Submit payment'));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('an unpaid bill: the breakdown, the UPI ID, and no ads', (tester) async {
    await _open(tester, 'b1');
    expect(find.text('Make payment'), findsOneWidget);
    expect(_amount(350000), findsOneWidget); // base
    expect(_amount(10000), findsOneWidget); // late fee
    expect(find.text('Green Park CHS'), findsOneWidget);
    expect(find.text('greenpark@okaxis'), findsOneWidget);
    expect(find.text('Open UPI app'), findsOneWidget);
    expect(find.text(_enterUtr), findsOneWidget);
    expect(find.text('Account number'), findsNothing);
    expect(find.byType(AdStrip), findsNothing);
  });

  testWidgets('bank details only: copy buttons and no UPI button', (tester) async {
    String? copied;
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, (call) async {
      if (call.method == 'Clipboard.setData') copied = (call.arguments as Map)['text'] as String;
      return null;
    });
    addTearDown(() => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, null));
    await _open(tester, 'b1', repo: _Repo(details: _bank));
    expect(find.text('HDFC Bank'), findsOneWidget);
    expect(find.text('Open UPI app'), findsNothing);
    expect(find.byTooltip('Copy UPI ID'), findsNothing);
    await tester.tap(find.byTooltip('Copy Account number'));
    await tester.pumpAndSettle();
    expect(copied, '123456789012');
    expect(find.text('Account number copied.'), findsOneWidget);
  });

  testWidgets('no payment details: says so, with no form', (tester) async {
    await _open(tester, 'b1', repo: _Repo(details: const SocietyPaymentDetails(configured: false, payablePaise: 360000)));
    expect(find.text('Your society has not added payment details yet.'), findsOneWidget);
    expect(find.text(_enterUtr), findsNothing);
  });

  testWidgets('no UPI app: a message, and the copy buttons stay', (tester) async {
    Uri? opened;
    await _open(tester, 'b1', overrides: [
      upiLauncherProvider.overrideWithValue((uri) async {
        opened = uri;
        return false;
      }),
    ]);
    await tester.tap(find.text('Open UPI app'));
    await tester.pumpAndSettle();
    expect(opened.toString(), _upi.upiLink);
    expect(find.textContaining('No UPI app could open this.'), findsOneWidget);
    expect(find.byTooltip('Copy UPI ID'), findsOneWidget);
  });

  testWidgets('the form starts with what the bill needs and checks before sending', (tester) async {
    final repo = _Repo();
    await _open(tester, 'b1', repo: repo);
    await _openForm(tester);
    expect(find.text('3600.00'), findsOneWidget);
    expect(find.text('12-digit UTR from your UPI app or bank SMS'), findsOneWidget);
    await tester.enterText(_field('Amount paid (₹)'), '3600.01');
    await _submit(tester);
    expect(find.text('This bill only needs ₹3,600.00 more.'), findsOneWidget);
    expect(find.text('Enter the UTR: 6 to 30 letters and digits.'), findsOneWidget);
    expect(repo.sent, isEmpty);
  });

  testWidgets('submitting sends once, goes back, and reloads without marking the bill paid', (tester) async {
    final repo = _Repo()..hold = Completer<void>();
    await _open(tester, 'b1', repo: repo);
    final before = repo.billCalls;
    await _openForm(tester);
    await tester.enterText(_field('Amount paid (₹)'), '1000');
    await tester.enterText(_field('UTR / reference number'), ' 412345678901 ');
    await tester.tap(find.widgetWithText(FilledButton, 'Submit payment'));
    await tester.pump();
    expect(tester.widget<FilledButton>(find.byType(FilledButton).last).onPressed, isNull); // disabled while sending
    repo.hold!.complete();
    await tester.pumpAndSettle();

    expect(repo.sent, [
      {'billId': 'b1', 'amountPaise': 100000, 'method': 'UPI', 'utr': '412345678901',
        'date': DateFormat('yyyy-MM-dd').format(indiaToday()), 'note': null},
    ]);
    expect(find.byType(SubmitPaymentScreen), findsNothing);
    expect(find.text('Submitted. Your committee will confirm it.'), findsOneWidget);
    expect(find.text('Waiting for confirmation'), findsOneWidget);
    expect(find.textContaining('Pay ₹2,600.00'), findsOneWidget);
    expect(find.text('Overdue'), findsOneWidget); // the bill's own status is untouched
    expect(repo.billCalls, greaterThan(before));
  });

  testWidgets('a UTR that was already used keeps the form open with the server message', (tester) async {
    final repo = _Repo()..failWith = const ApiError('This UTR was already submitted', status: 409);
    await _open(tester, 'b1', repo: repo);
    await _openForm(tester);
    await tester.enterText(_field('UTR / reference number'), '412345678901');
    await _submit(tester);
    expect(find.text('This UTR was already submitted'), findsOneWidget);
    expect(find.byType(SubmitPaymentScreen), findsOneWidget);
    expect(tester.widget<FilledButton>(find.widgetWithText(FilledButton, 'Submit payment')).onPressed, isNotNull);
  });

  testWidgets('a rejected payment shows the note and can be submitted again', (tester) async {
    await _open(tester, 'b1', repo: _Repo(payments: [_payment('FAILED', note: 'UTR not found')]));
    expect(find.text('Rejected: UTR not found'), findsOneWidget);
    await tester.tap(find.text('Submit again'));
    await tester.pumpAndSettle();
    expect(find.byType(SubmitPaymentScreen), findsOneWidget);
  });

  testWidgets('a confirmed payment says the committee confirmed it, with the time and no name', (tester) async {
    await _open(tester, 'b1', repo: _Repo(payments: [_payment('CONFIRMED', reviewedAt: DateTime(2026, 5, 2, 15))]));
    expect(find.text('Confirmed by your committee, 2 May 2026, 3:00 PM'), findsOneWidget);
  });

  testWidgets('nothing more to submit while the full amount, or three payments, wait', (tester) async {
    await _open(tester, 'b1', repo: _Repo(
        details: const SocietyPaymentDetails(configured: true, upiVpa: 'a@b'), payments: [_payment('SUBMITTED')]));
    expect(find.text('The full amount is waiting for your committee to confirm.'), findsOneWidget);
    expect(find.text(_enterUtr), findsNothing);

    await tester.pumpWidget(const SizedBox());
    await _open(tester, 'b1', repo: _Repo(payments: [for (var i = 0; i < 3; i++) _payment('SUBMITTED', id: 'p$i')]));
    expect(find.textContaining('3 payments for this bill are waiting'), findsOneWidget);
    expect(find.text(_enterUtr), findsNothing);
  });

  testWidgets('a paid bill has no payment card and owes nothing', (tester) async {
    await _open(tester, 'b2');
    expect(find.text('Make payment'), findsNothing);
    expect(find.text('Bill'), findsWidgets);
    expect(find.byType(PayToSocietyCard), findsNothing);
    expect(find.byType(FilledButton), findsNothing);
    expect(_amount(0), findsOneWidget); // total payable
  });

  testWidgets('an unknown bill says so', (tester) async {
    await _open(tester, 'nope');
    expect(find.text('Bill not found.'), findsOneWidget);
  });
}
