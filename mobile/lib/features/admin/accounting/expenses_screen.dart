import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../resident/dues/dues_screen.dart' show dateLabel;
import 'accounting_repository.dart';
import 'expense_forms.dart';
import '../../../core/theme.dart';
import '../../../shared/dark_pill_fab.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/chrome.dart';

/// Human text for the monthly schedule we create, e.g. "0 0 0 5 * *" -> "Monthly on day 5".
String scheduleLabel(String cron) {
  final parts = cron.trim().split(RegExp(r'\s+'));
  if (parts.length == 6 && parts[3] != '*' && int.tryParse(parts[3]) != null && parts[4] == '*' && parts[5] == '*') {
    return 'Monthly on day ${parts[3]}';
  }
  return cron;
}

class ExpensesScreen extends ConsumerWidget {
  const ExpensesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    return DefaultTabController(
      length: 2,
      child: Builder(builder: (ctx) {
        return Scaffold(
          appBar: SubPageAppBar(
            title: const Text('Expenses'),
            bottom: const TabBar(tabs: [Tab(text: 'Spent'), Tab(text: 'Recurring')]),
          ),
          floatingActionButton: canWrite
              ? DarkPillFab(
                  onPressed: () {
                    final recurring = DefaultTabController.of(ctx).index == 1;
                    Navigator.of(context).push(MaterialPageRoute<void>(
                      builder: (_) => recurring ? const AddRecurringScreen() : const AddExpenseScreen(),
                    ));
                  },
                  label: 'Add',
                )
              : null,
          body: TabBarView(children: [_SpentTab(canWrite: canWrite), const _RecurringTab()]),
        );
      }),
    );
  }
}

class _SpentTab extends ConsumerWidget {
  const _SpentTab({required this.canWrite});
  final bool canWrite;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final categories = ref.watch(expenseCategoriesProvider).valueOrNull ?? const <ExpenseCategory>[];
    final names = {for (final c in categories) c.id: c.name};
    final over = categories.where((c) => c.overBudget).toList();
    return AsyncBody<List<Expense>>(
      value: ref.watch(expensesProvider),
      onRetry: () => ref.invalidate(expensesProvider),
      data: (list) => RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(expensesProvider);
          await ref.read(expensesProvider.future);
        },
        child: list.isEmpty
            ? ListView(children: [
                if (over.isNotEmpty) Padding(padding: const EdgeInsets.all(16), child: OverBudgetBanner(over)),
                const SizedBox(height: 100),
                const Center(child: Text('No expenses recorded.')),
              ])
            : ListView.builder(
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 88),
                itemCount: list.length + (over.isEmpty ? 0 : 1),
                itemBuilder: (_, i) {
                  if (over.isNotEmpty) {
                    if (i == 0) return Padding(padding: const EdgeInsets.only(bottom: 12), child: OverBudgetBanner(over));
                    i -= 1;
                  }
                  final e = list[i];
                  return Card(
                    child: ListTile(
                      title: Text(names[e.categoryId] ?? 'Expense'),
                      subtitle: Text([
                        dateLabel(e.expenseDate),
                        if (e.vendor != null && e.vendor!.isNotEmpty) e.vendor!,
                        if (e.description != null && e.description!.isNotEmpty) e.description!,
                      ].join(' · ')),
                      trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                        if (e.hasInvoice)
                          IconButton(
                            tooltip: 'View invoice',
                            icon: const Icon(Icons.attach_file),
                            onPressed: () => _openInvoice(context, ref, e),
                          ),
                        AmountText(e.amountPaise, fontSize: 15, fontWeight: FontWeight.w600, alwaysShowPaise: true),
                      ]),
                      onLongPress: canWrite ? () => _delete(context, ref, e) : null,
                    ),
                  );
                },
              ),
      ),
    );
  }

  Future<void> _openInvoice(BuildContext context, WidgetRef ref, Expense e) async {
    await runWithToast(context, () async {
      final url = await ref.read(accountingRepositoryProvider).invoiceDownloadUrl(e.id);
      try {
        // A bare Dio: the signed link must not carry our login token.
        final res = await Dio().get<List<int>>(url, options: Options(responseType: ResponseType.bytes));
        final name = e.invoiceName;
        final dot = name.lastIndexOf('.');
        final ext = dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
        final mime = switch (ext) {
          'pdf' => pdfMime,
          'png' => 'image/png',
          'webp' => 'image/webp',
          _ => 'image/jpeg',
        };
        await saveAndOpenFile(Uint8List.fromList(res.data!), name, mime);
      } on DioException {
        throw const ApiError('Could not download the invoice. Please try again.');
      }
    });
  }

  Future<void> _delete(BuildContext context, WidgetRef ref, Expense e) async {
    final v = await promptFields(context,
        title: 'Delete this ${formatPaise(e.amountPaise)} expense?', labels: const ['Reason (required)'], confirm: 'Delete');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('A reason is required.')));
      return;
    }
    final ok = await runWithToast(context, () => ref.read(accountingRepositoryProvider).deleteExpense(e.id, v[0]));
    if (ok) ref.invalidate(expensesProvider);
  }
}

class _RecurringTab extends ConsumerWidget {
  const _RecurringTab();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return AsyncBody<List<RecurringExpense>>(
      value: ref.watch(recurringProvider),
      onRetry: () => ref.invalidate(recurringProvider),
      data: (list) => RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(recurringProvider);
          await ref.read(recurringProvider.future);
        },
        child: list.isEmpty
            ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No recurring expenses.'))])
            : ListView.builder(
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 88),
                itemCount: list.length,
                itemBuilder: (_, i) {
                  final r = list[i];
                  return Card(
                    child: ListTile(
                      title: Text(r.title),
                      subtitle: Text('${scheduleLabel(r.cronExpression)}${r.active ? '' : ' · paused'}'),
                      trailing: AmountText(r.amountPaise, fontSize: 15, fontWeight: FontWeight.w600, alwaysShowPaise: true),
                    ),
                  );
                },
              ),
      ),
    );
  }
}


/// DS4 (ADM-06): FT2's over-budget warning for this month, naming each category and its use.
class OverBudgetBanner extends StatelessWidget {
  const OverBudgetBanner(this.categories, {super.key});
  final List<ExpenseCategory> categories;

  @override
  Widget build(BuildContext context) {
    final names = [
      for (final c in categories) c.budgetUsedPercent == null ? c.name : '${c.name} (${c.budgetUsedPercent}%)',
    ].join(', ');
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: AppColors.dangerSoft,
        borderRadius: BorderRadius.circular(AppRadii.input),
        border: Border.all(color: AppColors.danger.withValues(alpha: 0.3)),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Icon(Icons.warning_amber_rounded, color: AppColors.danger, size: 20),
        const SizedBox(width: 8),
        Expanded(
          child: Text('Over budget this month: $names',
              style: const TextStyle(color: AppColors.danger, fontWeight: FontWeight.w600)),
        ),
      ]),
    );
  }
}
