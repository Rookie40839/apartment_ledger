import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/paging.dart';
import '../../../core/providers.dart';
import '../../resident/dues/dues_repository.dart' show LedgerEntry;

Map<String, int> _paiseMap(Map<String, dynamic> j, String key) {
  final v = j[key];
  if (v is! Map) throw FormatException('Missing or invalid "$key"');
  return {for (final e in v.entries) e.key as String: (e.value as num).toInt()};
}

/// DS4 (ADM-10): one row of GET /late-fee-waivers.
class LateFeeWaiver {
  const LateFeeWaiver({
    required this.id,
    required this.amountPaise,
    required this.reason,
    required this.createdAt,
    this.aptCode,
  });
  final String id;
  final int amountPaise;
  final String reason;
  final DateTime createdAt;
  final String? aptCode;

  factory LateFeeWaiver.fromJson(Map<String, dynamic> j) => LateFeeWaiver(
        id: jsonStr(j, 'id'),
        amountPaise: jsonInt(j, 'waivedAmountPaise'),
        reason: jsonStr(j, 'reason'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        createdAt: DateTime.tryParse(jsonStr(j, 'createdAt'))?.toLocal() ?? DateTime.fromMillisecondsSinceEpoch(0),
      );
}

class ExpenseCategory {
  const ExpenseCategory({
    required this.id,
    required this.name,
    this.monthlyBudgetPaise,
    this.spentThisMonthPaise = 0,
    this.budgetUsedPercent,
    this.overBudget = false,
  });
  final String id;
  final String name;

  // DS4 (ADM-06): FT2's budget usage, filled in by GET /expenses/categories for this IST month.
  final int? monthlyBudgetPaise;
  final int spentThisMonthPaise;
  final int? budgetUsedPercent; // null without a budget
  final bool overBudget;

  factory ExpenseCategory.fromJson(Map<String, dynamic> j) {
    int? optInt(String k) => j[k] is num ? (j[k] as num).toInt() : null;
    return ExpenseCategory(
      id: jsonStr(j, 'id'),
      name: jsonStr(j, 'name'),
      monthlyBudgetPaise: optInt('monthlyBudgetPaise'),
      spentThisMonthPaise: optInt('spentThisMonthPaise') ?? 0,
      budgetUsedPercent: optInt('budgetUsedPercent'),
      overBudget: j['overBudget'] == true,
    );
  }
}

class Expense {
  const Expense({
    required this.id,
    required this.categoryId,
    required this.expenseDate,
    required this.amountPaise,
    required this.deleted,
    this.vendor,
    this.description,
    this.invoiceKey,
    this.recurring = false,
  });
  final String id;
  final String categoryId;
  final bool recurring; // made by a recurring expense template
  final String? invoiceKey; // storage key of the attached invoice, if any
  final String expenseDate; // yyyy-MM-dd
  final int amountPaise;
  final bool deleted;
  final String? vendor;
  final String? description;

  factory Expense.fromJson(Map<String, dynamic> j) => Expense(
        id: jsonStr(j, 'id'),
        categoryId: jsonStr(j, 'categoryId'),
        expenseDate: jsonStr(j, 'expenseDate'),
        amountPaise: jsonInt(j, 'amountPaise'),
        deleted: jsonBool(j, 'deleted'),
        vendor: jsonStrOrNull(j, 'vendor'),
        description: jsonStrOrNull(j, 'description'),
        invoiceKey: jsonStrOrNull(j, 'invoiceS3Key'),
        recurring: j['isRecurring'] == true || j['recurring'] == true,
      );

  bool get hasInvoice => invoiceKey != null && invoiceKey!.isNotEmpty;

  /// The original file name, taken from the end of the storage key.
  String get invoiceName => hasInvoice ? invoiceKey!.split('/').last : 'invoice';
}

/// One page of expenses, newest first. [totalPaise] is the sum of all that match, not only of this page.
class ExpensePage {
  const ExpensePage(this.rows, this.totalPaise);
  final PageOf<Expense> rows;
  final int totalPaise;

  factory ExpensePage.fromJson(Map<String, dynamic> j) =>
      ExpensePage(PageOf.fromJson(j, Expense.fromJson), jsonInt(j, 'totalPaise'));
}

class RecurringExpense {
  const RecurringExpense({
    required this.id,
    required this.title,
    required this.amountPaise,
    required this.cronExpression,
    required this.active,
    this.vendorName,
    this.nextRunAt,
  });
  final String id;
  final String title;
  final int amountPaise;
  final String cronExpression;
  final bool active;
  final String? vendorName;
  final String? nextRunAt;

  factory RecurringExpense.fromJson(Map<String, dynamic> j) => RecurringExpense(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        amountPaise: jsonInt(j, 'amountPaise'),
        cronExpression: jsonStr(j, 'cronExpression'),
        active: jsonBool(j, 'active', alt: 'isActive'),
        vendorName: jsonStrOrNull(j, 'vendorName'),
        nextRunAt: jsonStrOrNull(j, 'nextRunAt'),
      );
}

class TrialBalance {
  const TrialBalance({required this.balances, required this.totalDebits, required this.totalCredits});
  final Map<String, int> balances;
  final int totalDebits;
  final int totalCredits;
  bool get balanced => totalDebits == totalCredits;

  factory TrialBalance.fromJson(Map<String, dynamic> j) => TrialBalance(
        balances: _paiseMap(j, 'accountBalancesPaise'),
        totalDebits: jsonInt(j, 'totalDebits'),
        totalCredits: jsonInt(j, 'totalCredits'),
      );
}

class DefaulterRow {
  const DefaulterRow({required this.flatId, required this.flatCode, required this.totalDuePaise, required this.unpaidBills});
  final String flatId;
  final String flatCode;
  final int totalDuePaise;
  final int unpaidBills;
  factory DefaulterRow.fromJson(Map<String, dynamic> j) => DefaulterRow(
        flatId: jsonStr(j, 'flatId'),
        flatCode: jsonStr(j, 'flatCode'),
        totalDuePaise: jsonInt(j, 'totalDuePaise'),
        unpaidBills: jsonInt(j, 'unpaidBillsCount'),
      );
}

class CollectionRow {
  const CollectionRow({
    required this.flatId,
    required this.flatCode,
    required this.collectedPaise,
    required this.paymentsCount,
    this.fromCreditPaise = 0,
    this.lastPaymentDate,
  });
  final String flatId;
  final String flatCode;
  final int collectedPaise; // money received, without credit spent on bills
  final int fromCreditPaise;
  final int paymentsCount;
  final String? lastPaymentDate;
  factory CollectionRow.fromJson(Map<String, dynamic> j) => CollectionRow(
        flatId: jsonStr(j, 'flatId'),
        flatCode: jsonStr(j, 'flatCode'),
        collectedPaise: jsonInt(j, 'totalCollectedPaise'),
        paymentsCount: jsonInt(j, 'paymentsCount'),
        fromCreditPaise: j['paidFromCreditPaise'] is num ? (j['paidFromCreditPaise'] as num).toInt() : 0,
        lastPaymentDate: jsonStrOrNull(j, 'lastPaymentDate'),
      );
}

class ProfitAndLoss {
  const ProfitAndLoss({
    required this.incomePaise,
    required this.expensePaise,
    required this.surplusPaise,
    required this.incomeBreakdown,
    required this.expenseBreakdown,
    this.basis,
  });

  /// The server's rule for what counts in the period, shown under the report.
  final String? basis;
  final int incomePaise;
  final int expensePaise;
  final int surplusPaise;
  final Map<String, int> incomeBreakdown;
  final Map<String, int> expenseBreakdown;
  factory ProfitAndLoss.fromJson(Map<String, dynamic> j) => ProfitAndLoss(
        incomePaise: jsonInt(j, 'totalIncomePaise'),
        expensePaise: jsonInt(j, 'totalExpensePaise'),
        surplusPaise: jsonInt(j, 'netSurplusPaise'),
        incomeBreakdown: _paiseMap(j, 'incomeBreakdownPaise'),
        expenseBreakdown: _paiseMap(j, 'expenseBreakdownPaise'),
        basis: jsonStrOrNull(j, 'basis'),
      );
}

class BalanceSheet {
  const BalanceSheet({
    required this.assetsTotal,
    required this.liabilitiesTotal,
    required this.balanced,
    required this.assets,
    required this.liabilities,
  });
  final int assetsTotal;
  final int liabilitiesTotal;
  final bool balanced;
  final Map<String, int> assets;
  final Map<String, int> liabilities;
  factory BalanceSheet.fromJson(Map<String, dynamic> j) => BalanceSheet(
        assetsTotal: jsonInt(j, 'totalAssetsPaise'),
        liabilitiesTotal: jsonInt(j, 'totalLiabilitiesAndEquityPaise'),
        balanced: jsonBool(j, 'balanced', alt: 'isBalanced'),
        assets: _paiseMap(j, 'assetsPaise'),
        liabilities: _paiseMap(j, 'liabilitiesAndEquityPaise'),
      );
}

/// Ledger accounts a manual journal may use. A flat's dues and credit change only with its bills, so the
/// server refuses them (LedgerAccounts.NOT_IN_JOURNALS).
const journalAccounts = <String, String>{
  'BANK': 'Bank',
  'MAINTENANCE_INCOME': 'Maintenance income',
  'LATE_FEE': 'Late fee income',
  'SPECIAL_CHARGE': 'Special charge income',
  'EXPENSE': 'Expense',
  'MANUAL': 'Manual adjustment',
};

/// Accounts older journals may show.
const _oldJournalAccounts = {
  'ACCOUNTS_RECEIVABLE': 'Accounts receivable (flat dues)',
  'RESIDENT_ADVANCE': 'Resident advance (flat credit)',
};

String journalAccountLabel(String code) => journalAccounts[code] ?? _oldJournalAccounts[code] ?? code;

class Journal {
  const Journal({
    required this.id,
    required this.entryDate,
    required this.debitAccount,
    required this.creditAccount,
    required this.amountPaise,
    required this.description,
  });
  final String id;
  final String entryDate; // yyyy-MM-dd
  final String debitAccount;
  final String creditAccount;
  final int amountPaise;
  final String description;

  factory Journal.fromJson(Map<String, dynamic> j) => Journal(
        id: jsonStr(j, 'id'),
        entryDate: jsonStr(j, 'entryDate'),
        debitAccount: jsonStr(j, 'debitAccount'),
        creditAccount: jsonStr(j, 'creditAccount'),
        amountPaise: jsonInt(j, 'debitAmountPaise'),
        description: jsonStr(j, 'description'),
      );
}

/// A flat's credit with the society (RESIDENT_ADVANCE), from GET /advances.
class AdvanceBalance {
  const AdvanceBalance({required this.flatId, required this.balancePaise, this.aptCode});
  final String flatId;
  final String? aptCode;
  final int balancePaise;
  factory AdvanceBalance.fromJson(Map<String, dynamic> j) => AdvanceBalance(
        flatId: jsonStr(j, 'flatId'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        balancePaise: jsonInt(j, 'balancePaise'),
      );
}

abstract class AccountingRepository {
  Future<List<AdvanceBalance>> advances();

  /// Records a refund the committee already paid out of [flatId]'s credit. [note] is required.
  Future<void> recordRefund({required String flatId, required int amountPaise, required String note});
  Future<List<Journal>> journals();
  Future<void> addJournal({
    required String debitAccount,
    required String creditAccount,
    required int amountPaise,
    required String description,
  });
  Future<List<ExpenseCategory>> categories();
  Future<List<LateFeeWaiver>> lateFeeWaivers();
  Future<ExpensePage> expensePage({String? categoryId, int page = 0});
  Future<List<RecurringExpense>> recurring();
  Future<void> addExpense({
    required String categoryId,
    required String expenseDate,
    required int amountPaise,
    String? vendor,
    String? description,
    String? invoiceS3Key,
  });

  /// Asks the server for a signed upload link for an invoice file.
  Future<({String url, String s3Key})> invoiceUploadTarget(String fileName, String contentType, int sizeBytes);

  /// A short-lived signed link to download the invoice attached to [expenseId].
  Future<String> invoiceDownloadUrl(String expenseId);
  Future<void> deleteExpense(String id, String reason);
  Future<void> addRecurring({
    required String categoryId,
    required String title,
    required int amountPaise,
    required String cron,
    String? vendorName,
  });

  /// No more expenses are posted for it; the ones already posted stay.
  Future<void> stopRecurring(String id);
  Future<TrialBalance> trialBalance();
  Future<List<DefaulterRow>> defaulters();
  Future<List<CollectionRow>> collections();
  Future<ProfitAndLoss> profitAndLoss(String from, String to);
  Future<BalanceSheet> balanceSheet();
  Future<List<LedgerEntry>> flatLedger(String flatId);

  /// Downloads an .xlsx export: [path] is e.g. `/ledger/export`.
  Future<Uint8List> export(String path);
}

class DioAccountingRepository implements AccountingRepository {
  DioAccountingRepository(this._dio);
  final Dio _dio;
  static const _base = '/admin/accounting';

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    } on TypeError {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  Future<List<T>> _list<T>(String path, T Function(Map<String, dynamic>) parse) => _run(() async {
        final res = await _dio.get<List<dynamic>>('$_base$path');
        return [for (final item in res.data!) parse(item as Map<String, dynamic>)];
      });

  Future<T> _one<T>(String path, T Function(Map<String, dynamic>) parse, {Map<String, dynamic>? query}) =>
      _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base$path', queryParameters: query);
        return parse(res.data!);
      });

  @override
  Future<List<AdvanceBalance>> advances() => _list('/advances', AdvanceBalance.fromJson);

  @override
  Future<void> recordRefund({required String flatId, required int amountPaise, required String note}) =>
      _run(() => _dio.post<void>('$_base/advances/refund',
          data: {'flatId': flatId, 'amountPaise': amountPaise, 'note': note}));

  @override
  Future<List<Journal>> journals() => _list('/journal', Journal.fromJson);

  @override
  Future<List<LateFeeWaiver>> lateFeeWaivers() => _list('/late-fee-waivers', LateFeeWaiver.fromJson);

  @override
  Future<void> addJournal({
    required String debitAccount,
    required String creditAccount,
    required int amountPaise,
    required String description,
  }) =>
      _run(() => _dio.post<void>('$_base/journal', data: {
            'debitAccountType': debitAccount,
            'creditAccountType': creditAccount,
            'amountPaise': amountPaise,
            'description': description,
          }));

  @override
  Future<List<ExpenseCategory>> categories() => _list('/expenses/categories', ExpenseCategory.fromJson);

  @override
  Future<ExpensePage> expensePage({String? categoryId, int page = 0}) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/expenses/page',
            queryParameters: {if (categoryId != null) 'categoryId': categoryId, 'page': page});
        return ExpensePage.fromJson(res.data!);
      });

  @override
  Future<List<RecurringExpense>> recurring() => _list('/expenses/recurring', RecurringExpense.fromJson);

  @override
  Future<void> addExpense({
    required String categoryId,
    required String expenseDate,
    required int amountPaise,
    String? vendor,
    String? description,
    String? invoiceS3Key,
  }) =>
      _run(() => _dio.post<void>('$_base/expenses', data: {
            if (invoiceS3Key != null) 'invoiceS3Key': invoiceS3Key,
            'categoryId': categoryId,
            'expenseDate': expenseDate,
            'amountPaise': amountPaise,
            'vendor': vendor,
            'description': description,
          }));

  @override
  Future<({String url, String s3Key})> invoiceUploadTarget(String fileName, String contentType, int sizeBytes) =>
      _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/expenses/invoice-upload-url',
            queryParameters: {'fileName': fileName, 'contentType': contentType, 'sizeBytes': sizeBytes});
        final data = res.data!;
        return (url: jsonStr(data, 'url'), s3Key: jsonStr(data, 's3Key'));
      });

  @override
  Future<String> invoiceDownloadUrl(String expenseId) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/expenses/$expenseId/invoice-url');
        return jsonStr(res.data!, 'url');
      });

  @override
  Future<void> deleteExpense(String id, String reason) =>
      _run(() => _dio.delete<void>('$_base/expenses/$id', queryParameters: {'reason': reason}));

  @override
  Future<void> addRecurring({
    required String categoryId,
    required String title,
    required int amountPaise,
    required String cron,
    String? vendorName,
  }) =>
      _run(() => _dio.post<void>('$_base/expenses/recurring', data: {
            'categoryId': categoryId,
            'title': title,
            'amountPaise': amountPaise,
            'cronExpression': cron,
            'vendorName': vendorName,
          }));

  @override
  Future<void> stopRecurring(String id) => _run(() => _dio.delete<void>('$_base/expenses/recurring/$id'));

  @override
  Future<TrialBalance> trialBalance() => _one('/ledger/trial-balance', TrialBalance.fromJson);

  @override
  Future<List<DefaulterRow>> defaulters() => _list('/reports/defaulters', DefaulterRow.fromJson);

  @override
  Future<List<CollectionRow>> collections() => _list('/reports/collections', CollectionRow.fromJson);

  @override
  Future<ProfitAndLoss> profitAndLoss(String from, String to) =>
      _one('/reports/pnl', ProfitAndLoss.fromJson, query: {'from': from, 'to': to});

  @override
  Future<BalanceSheet> balanceSheet() => _one('/reports/balance-sheet', BalanceSheet.fromJson);

  @override
  Future<List<LedgerEntry>> flatLedger(String flatId) => _list('/ledger/flat/$flatId', LedgerEntry.fromJson);

  @override
  Future<Uint8List> export(String path) => _run(() async {
        final res = await _dio.get<List<int>>('$_base$path', options: Options(responseType: ResponseType.bytes));
        return Uint8List.fromList(res.data!);
      });
}

final accountingRepositoryProvider =
    Provider<AccountingRepository>((ref) => DioAccountingRepository(ref.watch(apiClientProvider).dio));

final advancesProvider =
    FutureProvider.autoDispose<List<AdvanceBalance>>((ref) => ref.watch(accountingRepositoryProvider).advances());
final journalsProvider =
    FutureProvider.autoDispose<List<Journal>>((ref) => ref.watch(accountingRepositoryProvider).journals());
final expenseCategoriesProvider =
    FutureProvider.autoDispose<List<ExpenseCategory>>((ref) => ref.watch(accountingRepositoryProvider).categories());
final expensesProvider = FutureProvider.autoDispose.family<ExpensePage, ({String? categoryId, int page})>(
    (ref, q) => ref.watch(accountingRepositoryProvider).expensePage(categoryId: q.categoryId, page: q.page));
final recurringProvider =
    FutureProvider.autoDispose<List<RecurringExpense>>((ref) => ref.watch(accountingRepositoryProvider).recurring());
final trialBalanceProvider =
    FutureProvider.autoDispose<TrialBalance>((ref) => ref.watch(accountingRepositoryProvider).trialBalance());
final defaultersProvider =
    FutureProvider.autoDispose<List<DefaulterRow>>((ref) => ref.watch(accountingRepositoryProvider).defaulters());
final collectionsProvider =
    FutureProvider.autoDispose<List<CollectionRow>>((ref) => ref.watch(accountingRepositoryProvider).collections());
final balanceSheetProvider =
    FutureProvider.autoDispose<BalanceSheet>((ref) => ref.watch(accountingRepositoryProvider).balanceSheet());
final flatLedgerProvider = FutureProvider.autoDispose.family<List<LedgerEntry>, String>(
    (ref, flatId) => ref.watch(accountingRepositoryProvider).flatLedger(flatId));

final lateFeeWaiversProvider =
    FutureProvider.autoDispose<List<LateFeeWaiver>>((ref) => ref.watch(accountingRepositoryProvider).lateFeeWaivers());
