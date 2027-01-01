import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/expenses_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements AccountingRepository {
  _Repo(this.cats);
  final List<ExpenseCategory> cats;
  @override
  Future<List<ExpenseCategory>> categories() async => cats;
  @override
  Future<ExpensePage> expensePage({String? categoryId, int page = 0}) async => ExpensePage(PageOf.single(const []), 0);
  @override
  Future<List<RecurringExpense>> recurring() async => const [];
}

Future<void> _open(WidgetTester tester, List<ExpenseCategory> cats) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [accountingRepositoryProvider.overrideWithValue(_Repo(cats)), sessionOverride(AppRole.accountant)],
    child: const MaterialApp(home: ExpensesScreen()),
  ));
  await tester.pumpAndSettle();
}

void main() {
  test('reads FT2 budget usage from the category list', () {
    final c = ExpenseCategory.fromJson({
      'id': 'c1', 'name': 'Electricity', 'monthlyBudgetPaise': 500000, 'spentThisMonthPaise': 560000,
      'budgetUsedPercent': 112, 'overBudget': true,
    });
    expect(c.overBudget, isTrue);
    expect(c.budgetUsedPercent, 112);
    final plain = ExpenseCategory.fromJson({'id': 'c2', 'name': 'Water'});
    expect(plain.overBudget, isFalse);
    expect(plain.budgetUsedPercent, isNull);
  });

  testWidgets('an over-budget category shows the banner with its use', (tester) async {
    await _open(tester, const [
      ExpenseCategory(id: 'c1', name: 'Electricity', budgetUsedPercent: 112, overBudget: true),
      ExpenseCategory(id: 'c2', name: 'Water', budgetUsedPercent: 40),
    ]);
    expect(find.textContaining('Over budget this month: Electricity (112%)', findRichText: true), findsOneWidget);
  });

  testWidgets('no banner when every category is within budget', (tester) async {
    await _open(tester, const [ExpenseCategory(id: 'c2', name: 'Water', budgetUsedPercent: 40)]);
    expect(find.textContaining('Over budget'), findsNothing);
  });
}
