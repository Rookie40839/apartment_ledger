import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/advances_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements AccountingRepository {
  List<AdvanceBalance> list = const [AdvanceBalance(flatId: 'f1', aptCode: 'A-101', balancePaise: 75050)];
  final refunds = <(String, int, String)>[];

  @override
  Future<List<AdvanceBalance>> advances() async => list;

  @override
  Future<void> recordRefund({required String flatId, required int amountPaise, required String note}) async {
    refunds.add((flatId, amountPaise, note));
    list = const [];
  }
}

Future<_Repo> _open(WidgetTester tester) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [accountingRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: AdvancesScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  test('refundError', () {
    expect(refundError(paise: 100, balancePaise: 100, note: 'cash'), isNull);
    expect(refundError(paise: 101, balancePaise: 100, note: 'cash'), contains('more than the credit'));
    expect(refundError(paise: 0, balancePaise: 100, note: 'cash'), isNotNull);
    expect(refundError(paise: null, balancePaise: 100, note: 'cash'), isNotNull);
    expect(refundError(paise: 50, balancePaise: 100, note: '  '), isNotNull);
  });

  testWidgets('lists credit and records a full refund in paise', (tester) async {
    final repo = await _open(tester);
    expect(find.text('A-101'), findsOneWidget);
    expect(find.text('Credit ₹750.50'), findsOneWidget);

    await tester.tap(find.widgetWithText(TextButton, 'Record refund'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(TextField, '750.50'), findsOneWidget); // prefilled with the whole balance
    await tester.enterText(find.widgetWithText(TextField, 'How it was paid (required)'), 'Cheque 004512');
    await tester.tap(find.widgetWithText(FilledButton, 'Record refund'));
    await tester.pumpAndSettle();

    expect(repo.refunds, [('f1', 75050, 'Cheque 004512')]);
    expect(find.text('No flat has credit right now.'), findsOneWidget);
  });

  testWidgets('a refund above the credit is refused and never sent', (tester) async {
    final repo = await _open(tester);
    await tester.tap(find.widgetWithText(TextButton, 'Record refund'));
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, '750.50'), '800');
    await tester.enterText(find.widgetWithText(TextField, 'How it was paid (required)'), 'cash');
    await tester.tap(find.widgetWithText(FilledButton, 'Record refund'));
    await tester.pumpAndSettle();

    expect(find.textContaining('more than the credit'), findsOneWidget);
    expect(repo.refunds, isEmpty);
  });
}
