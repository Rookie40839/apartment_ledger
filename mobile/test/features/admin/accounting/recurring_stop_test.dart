import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/expenses_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements AccountingRepository {
  final stopped = <String>[];
  @override
  Future<List<ExpenseCategory>> categories() async => const [];
  @override
  Future<ExpensePage> expensePage({String? categoryId, int page = 0}) async => ExpensePage(PageOf.single(const []), 0);
  @override
  Future<List<RecurringExpense>> recurring() async => [
        if (stopped.isEmpty)
          const RecurringExpense(id: 'r1', title: 'Guard salary', amountPaise: 1500000, cronExpression: '0 0 0 5 * *', active: true),
      ];
  @override
  Future<void> stopRecurring(String id) async => stopped.add(id);
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [accountingRepositoryProvider.overrideWithValue(repo), sessionOverride(role)],
    child: const MaterialApp(home: ExpensesScreen()),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Recurring'));
  await tester.pumpAndSettle();
  expect(find.text('Guard salary'), findsOneWidget);
  return repo;
}

void main() {
  testWidgets('a recurring expense is stopped after a confirmation', (tester) async {
    final repo = await _open(tester, AppRole.accountant);
    await tester.tap(find.byTooltip('Stop'));
    await tester.pumpAndSettle();
    expect(repo.stopped, isEmpty);
    await tester.tap(find.widgetWithText(FilledButton, 'Stop'));
    await tester.pumpAndSettle();
    expect(repo.stopped, ['r1']);
    expect(find.text('Guard salary'), findsNothing);
  });

  testWidgets('an auditor cannot stop one', (tester) async {
    await _open(tester, AppRole.auditor);
    expect(find.byTooltip('Stop'), findsNothing);
  });
}
