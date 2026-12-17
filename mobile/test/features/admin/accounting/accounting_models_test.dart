import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/expense_forms.dart';
import 'package:apartment_ledger/features/admin/accounting/expenses_screen.dart' show scheduleLabel;
import 'package:apartment_ledger/features/admin/accounting/reports_screens.dart' show accountLabel;
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('monthlyCron', () {
    test('uses the 6-field form Spring parses', () {
      expect(monthlyCron(1), '0 0 0 1 * *');
      expect(monthlyCron(28), '0 0 0 28 * *');
    });
    test('rejects days that some months lack', () {
      expect(() => monthlyCron(29), throwsArgumentError);
      expect(() => monthlyCron(0), throwsArgumentError);
    });
    test('scheduleLabel reads back what monthlyCron wrote', () {
      expect(scheduleLabel(monthlyCron(5)), 'Monthly on day 5');
      expect(scheduleLabel('0 0 1 * *'), '0 0 1 * *');
    });
  });

  group('checkAmount', () {
    test('accepts rupees with up to 2 decimals', () {
      expect(checkAmount('1500').paise, 150000);
      expect(checkAmount('1500.5').paise, 150050);
    });
    test('rejects zero, 3 decimals and text', () {
      expect(checkAmount('0').error, isNotNull);
      expect(checkAmount('1.234').error, isNotNull);
      expect(checkAmount('abc').error, isNotNull);
    });
  });

  test('accountLabel prettifies codes', () {
    expect(accountLabel('SOCIETY_BANK'), 'Society bank');
    expect(accountLabel('CASH'), 'Cash');
  });

  group('models', () {
    test('Expense.fromJson reads fields and the deleted flag', () {
      final e = Expense.fromJson({
        'id': 'e1',
        'categoryId': 'c1',
        'expenseDate': '2026-12-01',
        'amountPaise': 250000,
        'deleted': true,
        'vendor': 'ACME',
      });
      expect(e.amountPaise, 250000);
      expect(e.deleted, isTrue);
      expect(e.vendor, 'ACME');
      expect(e.description, isNull);
    });

    test('Expense.fromJson fails on a missing amount', () {
      expect(
        () => Expense.fromJson({'id': 'e1', 'categoryId': 'c1', 'expenseDate': '2026-12-01'}),
        throwsA(isA<FormatException>()),
      );
    });

    test('RecurringExpense reads active under either name', () {
      final base = {'id': 'r', 'title': 'Guard', 'amountPaise': 1, 'cronExpression': '0 0 0 1 * *'};
      expect(RecurringExpense.fromJson({...base, 'active': true}).active, isTrue);
      expect(RecurringExpense.fromJson({...base, 'isActive': true}).active, isTrue);
      expect(RecurringExpense.fromJson({...base, 'active': false}).active, isFalse);
    });

    test('TrialBalance.balanced compares debits and credits', () {
      final t = TrialBalance.fromJson({
        'accountBalancesPaise': {'CASH': 100},
        'totalDebits': 500,
        'totalCredits': 500,
      });
      expect(t.balanced, isTrue);
      expect(t.balances['CASH'], 100);
      expect(
        TrialBalance.fromJson({'accountBalancesPaise': <String, dynamic>{}, 'totalDebits': 5, 'totalCredits': 4}).balanced,
        isFalse,
      );
    });

    test('ProfitAndLoss and BalanceSheet parse breakdown maps', () {
      final p = ProfitAndLoss.fromJson({
        'totalIncomePaise': 1000,
        'totalExpensePaise': 400,
        'netSurplusPaise': 600,
        'incomeBreakdownPaise': {'MAINTENANCE': 1000},
        'expenseBreakdownPaise': {'EXPENSE': 400},
      });
      expect(p.surplusPaise, 600);
      expect(p.incomeBreakdown['MAINTENANCE'], 1000);
      final b = BalanceSheet.fromJson({
        'totalAssetsPaise': 10,
        'totalLiabilitiesAndEquityPaise': 10,
        'balanced': true,
        'assetsPaise': {'CASH': 10},
        'liabilitiesAndEquityPaise': {'EQUITY': 10},
      });
      expect(b.balanced, isTrue);
      expect(b.assets['CASH'], 10);
    });

    test('Defaulter and Collection rows parse', () {
      final d = DefaulterRow.fromJson(
          {'flatId': 'f', 'flatCode': 'A-101', 'totalDuePaise': 5000, 'unpaidBillsCount': 2});
      expect(d.unpaidBills, 2);
      final c = CollectionRow.fromJson(
          {'flatId': 'f', 'flatCode': 'A-101', 'totalCollectedPaise': 9000, 'paymentsCount': 3});
      expect(c.lastPaymentDate, isNull);
      expect(c.collectedPaise, 9000);
      expect(c.fromCreditPaise, 0);
    });
  });
}
