import 'package:apartment_ledger/features/resident/dashboard_repository.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/dues_screen.dart';
import 'package:apartment_ledger/features/resident/dues/pay_several_screen.dart';
import 'package:apartment_ledger/features/resident/dues/utr_payment.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

final _now = indiaToday();
String _month(int back) => DateFormat('yyyy-MM-dd').format(DateTime(_now.year, _now.month - back));
String _name(int back) => DateFormat('MMMM y').format(DateTime(_now.year, _now.month - back));

Bill _bill(String id, int monthsBack) => Bill(
    id: id, billingMonth: _month(monthsBack), baseAmountPaise: 100000, lateFeePaise: 0, totalPaise: 100000,
    amountPaidPaise: 0, status: 'PENDING', dueDate: _month(monthsBack));

class _Repo extends Fake implements DuesRepository {
  _Repo(this.list);
  final List<Bill> list;
  List<Allocation>? sent;
  String? utr;

  @override
  Future<List<Bill>> bills() async => list;
  @override
  Future<List<Payment>> payments() async => const [];
  @override
  Future<int> advanceBalance() async => 0;
  @override
  Future<SocietyPaymentDetails> paymentDetails(String billId) async => const SocietyPaymentDetails(
      configured: true, upiVpa: 'soc@okaxis', upiLink: 'upi://pay?pa=soc@okaxis&am=1000.00', payablePaise: 100000);
  @override
  Future<void> submitPayment({required List<Allocation> allocations, required String method, required String utr,
      required String paymentDate, String? note, int extraPaise = 0}) async {
    sent = allocations;
    this.utr = utr;
  }
}

Future<void> _open(WidgetTester tester, _Repo repo) async {
  tester.view.physicalSize = const Size(800, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [
      duesRepositoryProvider.overrideWithValue(repo),
      residentDashboardProvider.overrideWith((ref) async => const ResidentDashboard(
          totalUnpaidAmount: 0, pendingComplaints: 0, upcomingMeetings: 0, unreadNotices: 0)),
    ],
    child: const MaterialApp(home: DuesScreen()),
  ));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('tick two of three bills, pay the total, and send one UTR', (tester) async {
    final repo = _Repo([_bill('b0', 0), _bill('b1', 1), _bill('b2', 2)]);
    await _open(tester, repo);
    await tester.tap(find.text('Pay all due')); // several bills are due, so this opens the picker
    await tester.pumpAndSettle();
    expect(find.text('I have paid: enter UTR'), findsNothing); // nothing ticked yet

    await tester.tap(find.text(_name(0)));
    await tester.tap(find.text(_name(1)));
    await tester.pumpAndSettle();
    expect(find.textContaining('Pay ₹2,000.00'), findsOneWidget);
    expect(find.text('soc@okaxis'), findsOneWidget);
    expect(find.text('Open UPI app'), findsNothing); // its link has one bill's amount

    await tester.tap(find.text('I have paid: enter UTR'));
    await tester.pumpAndSettle();
    expect(find.text('One transfer for 2 bills'), findsOneWidget);
    await tester.enterText(find.widgetWithText(TextField, '${_name(1)} (₹)'), '600');
    await tester.enterText(find.widgetWithText(TextField, 'UTR / reference number'), '412345678901');
    await tester.tap(find.widgetWithText(FilledButton, 'Submit payment'));
    await tester.pumpAndSettle();

    expect(repo.sent, [(billId: 'b1', amountPaise: 60000), (billId: 'b0', amountPaise: 100000)]);
    expect(repo.utr, '412345678901');
    expect(find.byType(PaySeveralScreen), findsNothing);
    expect(find.text('Submitted. Your committee will confirm it.'), findsOneWidget);
  });

  testWidgets('not offered for a single unpaid bill', (tester) async {
    await _open(tester, _Repo([_bill('b0', 0)]));
    expect(find.text('Pay several bills'), findsNothing);
  });
}
