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
          appBar: AppBar(
            title: const Text('Expenses'),
            bottom: const TabBar(tabs: [Tab(text: 'Spent'), Tab(text: 'Recurring')]),
          ),
          floatingActionButton: canWrite
              ? FloatingActionButton.extended(
                  onPressed: () {
                    final recurring = DefaultTabController.of(ctx).index == 1;
                    Navigator.of(context).push(MaterialPageRoute<void>(
                      builder: (_) => recurring ? const AddRecurringScreen() : const AddExpenseScreen(),
                    ));
                  },
                  icon: const Icon(Icons.add),
                  label: const Text('Add'),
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
    final names = {
      for (final c in ref.watch(expenseCategoriesProvider).valueOrNull ?? const <ExpenseCategory>[]) c.id: c.name,
    };
    return AsyncBody<List<Expense>>(
      value: ref.watch(expensesProvider),
      onRetry: () => ref.invalidate(expensesProvider),
      data: (list) => RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(expensesProvider);
          await ref.read(expensesProvider.future);
        },
        child: list.isEmpty
            ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No expenses recorded.'))])
            : ListView.builder(
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 88),
                itemCount: list.length,
                itemBuilder: (_, i) {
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
                        Text(formatPaise(e.amountPaise), style: Theme.of(context).textTheme.titleMedium),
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
                      trailing: Text(formatPaise(r.amountPaise), style: Theme.of(context).textTheme.titleMedium),
                    ),
                  );
                },
              ),
      ),
    );
  }
}
