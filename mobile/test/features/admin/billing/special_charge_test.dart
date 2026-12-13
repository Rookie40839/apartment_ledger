import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/billing/special_charge.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo implements SpecialChargeRepository {
  final calls = <Map<String, Object>>[];
  @override
  Future<void> create({required String flatId, required String title, required int amountPaise, required DateTime dueDate}) async {
    calls.add({'flatId': flatId, 'title': title, 'amountPaise': amountPaise, 'dueDate': dueDate});
  }
}

void main() {
  test('the form is checked the way the server checks it', () {
    final due = DateTime(2027, 1, 15);
    expect(specialChargeError(title: ' ', paise: 100, dueDate: due), contains('what the charge is for'));
    expect(specialChargeError(title: 'x' * 201, paise: 100, dueDate: due), contains('200'));
    expect(specialChargeError(title: 'Pipe repair', paise: null, dueDate: due), contains('amount'));
    expect(specialChargeError(title: 'Pipe repair', paise: 0, dueDate: due), contains('amount'));
    expect(specialChargeError(title: 'Pipe repair', paise: 150000, dueDate: null), contains('due date'));
    expect(specialChargeError(title: 'Pipe repair', paise: 150000, dueDate: due), isNull);
  });

  test('SUPER_ADMIN, ADMIN and ACCOUNTANT may add one; AUDITOR and residents may not', () {
    expect(AppRole.values.where((r) => r.canAddSpecialCharge).toSet(),
        {AppRole.superAdmin, AppRole.admin, AppRole.accountant});
  });

  testWidgets('the dialog refuses an empty form, then sends paise and the date', (tester) async {
    final repo = _Repo();
    bool? result;
    await tester.pumpWidget(ProviderScope(
      overrides: [specialChargeRepositoryProvider.overrideWithValue(repo)],
      child: MaterialApp(
        home: Builder(
          builder: (context) => TextButton(
            onPressed: () async => result = await showDialog<bool>(
              context: context,
              builder: (_) => const SpecialChargeDialog(flatId: 'f1', flatLabel: 'A-101'),
            ),
            child: const Text('open'),
          ),
        ),
      ),
    ));
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    expect(find.text('Special charge for A-101'), findsOneWidget);

    await tester.tap(find.text('Add charge'));
    await tester.pumpAndSettle();
    expect(find.text('Enter what the charge is for.'), findsOneWidget);
    expect(repo.calls, isEmpty);

    await tester.enterText(find.widgetWithText(TextField, 'What it is for'), 'Pipe repair');
    await tester.enterText(find.widgetWithText(TextField, 'Amount (₹)'), '1500.50');
    await tester.tap(find.text('Choose the due date'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('OK'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Add charge'));
    await tester.pumpAndSettle();

    expect(repo.calls, hasLength(1));
    expect(repo.calls.single['flatId'], 'f1');
    expect(repo.calls.single['title'], 'Pipe repair');
    expect(repo.calls.single['amountPaise'], 150050);
    expect(repo.calls.single['dueDate'], isA<DateTime>());
    expect(result, isTrue);
  });
}
