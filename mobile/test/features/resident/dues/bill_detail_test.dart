import 'package:apartment_ledger/features/resident/dues/bill_detail_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/shared/ad_strip.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements DuesRepository {
  _Repo(this.list);
  final List<Bill> list;
  @override
  Future<List<Bill>> bills() async => list;
  @override
  Future<List<Payment>> payments() async => const [];
}

const _unpaid = Bill(id: 'b1', billingMonth: '2026-12-01', baseAmountPaise: 350000, lateFeePaise: 10000,
    totalPaise: 360000, amountPaidPaise: 0, status: 'OVERDUE', dueDate: '2026-12-10');
const _paid = Bill(id: 'b2', billingMonth: '2026-11-01', baseAmountPaise: 350000, lateFeePaise: 0,
    totalPaise: 350000, amountPaidPaise: 350000, status: 'PAID', dueDate: '2026-11-10');

Future<void> _open(WidgetTester tester, String id) async {
  tester.view.physicalSize = const Size(800, 1800);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [duesRepositoryProvider.overrideWithValue(_Repo(const [_unpaid, _paid]))],
    child: MaterialApp(home: BillDetailScreen(billId: id)),
  ));
  await tester.pumpAndSettle();
}

Finder _amount(int paise) => find.byWidgetPredicate((w) => w is AmountText && w.paise == paise);

void main() {
  testWidgets('an unpaid bill: Make payment, the breakdown, Razorpay, and one pay button for the whole amount',
      (tester) async {
    await _open(tester, 'b1');
    expect(find.text('Make payment'), findsOneWidget);
    expect(find.text('December 2026'), findsOneWidget);
    expect(_amount(350000), findsOneWidget); // base
    expect(_amount(10000), findsOneWidget); // late fee
    expect(find.text('Online · Razorpay'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, 'Pay ₹3,600.00'), findsOneWidget);
    // DS3: no partial payment, and no ads on payment screens.
    expect(find.byType(Switch), findsNothing);
    expect(find.textContaining('part of the amount'), findsNothing);
    expect(find.byType(AdStrip), findsNothing);
  });

  testWidgets('a paid bill has no pay button and owes nothing', (tester) async {
    await _open(tester, 'b2');
    expect(find.text('Make payment'), findsNothing);
    expect(find.text('Bill'), findsWidgets);
    expect(find.byType(FilledButton), findsNothing);
    expect(find.text('Online · Razorpay'), findsNothing);
    expect(_amount(0), findsOneWidget); // total payable
  });

  testWidgets('an unknown bill says so', (tester) async {
    await _open(tester, 'nope');
    expect(find.text('Bill not found.'), findsOneWidget);
  });
}
