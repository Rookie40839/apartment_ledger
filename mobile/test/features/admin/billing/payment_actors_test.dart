import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

// Local times, so the expected text does not depend on the machine's time zone.
String _at(int hour) => DateTime(2026, 12, 5, hour).toIso8601String();
final _asha = {'name': 'Asha Rao', 'role': 'SUPER_ADMIN', 'at': _at(15)};

Payment _payment(String id, String status, Map<String, Object?> actors) => Payment.fromJson(
    {'id': id, 'billId': 'b', 'amountPaise': 5000, 'status': status, 'paymentMethod': 'CASH', 'aptCode': id, ...actors});

class _Repo extends Fake implements BillingRepository {
  @override
  Future<PageOf<Bill>> billPage(BillQuery query) async => PageOf.single(const []);
  @override
  Future<BillSummary> billSummary({String? month}) async => const BillSummary();
  @override
  Future<List<Payment>> flaggedPayments() async => const [];
  @override
  Future<List<SubmittedPayment>> submittedPayments() async => [
        SubmittedPayment.fromJson({
          'id': 's', 'amountPaise': 100, 'enteredBy': {'name': 'Meera Shah', 'role': 'RESIDENT', 'at': _at(9)},
        }),
      ];
  @override
  Future<PageOf<Payment>> paymentPage(int page) async => PageOf.single([
        _payment('A-1', 'CONFIRMED', {'enteredBy': _asha, 'confirmedBy': _asha}),
        _payment('A-2', 'FAILED', {'enteredBy': {'name': 'System (online payment)'}, 'rejectedBy': _asha}),
        _payment('A-3', 'CONFIRMED', {'enteredBy': _asha}),
      ]);
}

void main() {
  testWidgets('an auditor sees who entered and who confirmed or rejected each payment', (tester) async {
    tester.view.physicalSize = const Size(900, 2400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(ProviderScope(
      overrides: [sessionOverride(AppRole.auditor), billingRepositoryProvider.overrideWithValue(_Repo())],
      child: const MaterialApp(home: BillingScreen(showPayments: true)),
    ));
    await tester.pumpAndSettle();
    expect(find.text('Entered by Meera Shah (Resident), 5 Dec 2026, 9:00 AM'), findsOneWidget);
    expect(find.text('Entered by Asha Rao (Super admin), 5 Dec 2026, 3:00 PM'), findsNWidgets(2));
    expect(find.text('Confirmed by Asha Rao (Super admin), 5 Dec 2026, 3:00 PM'), findsOneWidget);
    expect(find.text('Entered by System (online payment)'), findsOneWidget);
    expect(find.text('Rejected by Asha Rao (Super admin), 5 Dec 2026, 3:00 PM'), findsOneWidget);
    expect(find.text('Confirmed by: not recorded'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, 'Confirm'), findsNothing);
  });
}
