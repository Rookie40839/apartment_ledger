import 'package:apartment_ledger/features/resident/dashboard_repository.dart';
import 'package:apartment_ledger/features/resident/dashboard_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/dues_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

Bill _bill(String id, String month, String status, {int paid = 0}) => Bill(
    id: id, billingMonth: month, baseAmountPaise: 1000, lateFeePaise: 0, totalPaise: 1000,
    amountPaidPaise: paid, status: status, dueDate: month);

Payment _payment(String billId, String status, {String? note}) => Payment(
    id: '$billId$status', billId: billId, amountPaise: 1000, status: status,
    submittedAt: DateTime(2026, 5, 1), reviewNote: note);

class _Repo extends Fake implements DuesRepository {
  @override
  Future<List<Bill>> bills() async => [
        _bill('w', '2026-05-01', 'PENDING'),
        _bill('r', '2026-04-01', 'OVERDUE'),
        _bill('c', '2026-03-01', 'PAID', paid: 1000),
      ];
  @override
  Future<List<Payment>> payments() async =>
      [_payment('w', 'SUBMITTED'), _payment('r', 'FAILED', note: 'Wrong UTR'), _payment('c', 'FAILED', note: 'Old')];
  @override
  Future<int> advanceBalance() async => 0;
}

Future<void> _open(WidgetTester tester, Widget screen) async {
  tester.view.physicalSize = const Size(800, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [
      duesRepositoryProvider.overrideWithValue(_Repo()),
      residentDashboardProvider.overrideWith((ref) async => const ResidentDashboard(
          totalUnpaidAmount: 2000, pendingComplaints: 0, upcomingMeetings: 0, unreadNotices: 0)),
    ],
    child: MaterialApp(home: screen),
  ));
  await tester.pumpAndSettle();
}

void main() {
  for (final (name, screen) in [('My dues', const DuesScreen()), ('Home', const ResidentDashboardScreen())]) {
    testWidgets('$name shows a waiting payment and a rejection, only on unpaid bills', (tester) async {
      await _open(tester, screen);
      expect(find.text('Payment submitted'), findsOneWidget);
      expect(find.text('Rejected: Wrong UTR'), findsOneWidget);
      expect(find.text('Rejected: Old'), findsNothing);
    });
  }
}
