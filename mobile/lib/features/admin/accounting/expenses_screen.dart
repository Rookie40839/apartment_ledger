import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../resident/dues/ledger_screen.dart' show shortDayLabel;
import 'accounting_repository.dart';
import 'expense_forms.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../../shared/segmented_tabs.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/pager.dart';

/// Human text for the monthly schedule we create, e.g. "0 0 0 5 * *" -> "Monthly on day 5".
String scheduleLabel(String cron) {
  final parts = cron.trim().split(RegExp(r'\s+'));
  if (parts.length == 6 && parts[3] != '*' && int.tryParse(parts[3]) != null && parts[4] == '*' && parts[5] == '*') {
    return 'Monthly on day ${parts[3]}';
  }
  return cron;
}

class ExpensesScreen extends ConsumerStatefulWidget {
  const ExpensesScreen({super.key});

  @override
  ConsumerState<ExpensesScreen> createState() => _ExpensesScreenState();
}

class _ExpensesScreenState extends ConsumerState<ExpensesScreen> {
  bool _recurring = false;

  @override
  Widget build(BuildContext context) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    final categories = ref.watch(expenseCategoriesProvider).valueOrNull ?? const <ExpenseCategory>[];
    final over = categories.where((c) => c.overBudget).toList();
    final header = <Widget>[
      const PageHeader(
        eyebrow: 'Accounts · Admin',
        title: 'Expenses',
        subtitle: 'Record, categorise and track society spending.',
      ),
      const AdStrip(placement: AdPlacement.top, screen: 'EXPENSES'),
      const SizedBox(height: 12),
      if (over.isNotEmpty) ...[OverBudgetBanner(over), const SizedBox(height: 12)],
      SegmentedTabs<bool>(
        segments: const [(false, 'Spent'), (true, 'Recurring')],
        selected: _recurring,
        onChanged: (v) => setState(() => _recurring = v),
      ),
      const SizedBox(height: 12),
    ];
    return Scaffold(
      body: AnimatedSwitcher(
        duration: Motion.enabled(context) ? const Duration(milliseconds: 220) : Duration.zero,
        child: _recurring
            ? _RecurringTab(key: const ValueKey('recurring'), header: header, canWrite: canWrite)
            : _SpentTab(key: const ValueKey('spent'), canWrite: canWrite, header: header),
      ),
    );
  }
}

class _SpentTab extends ConsumerStatefulWidget {
  const _SpentTab({super.key, required this.canWrite, required this.header});
  final bool canWrite;
  final List<Widget> header;

  @override
  ConsumerState<_SpentTab> createState() => _SpentTabState();
}

class _SpentTabState extends ConsumerState<_SpentTab> {
  String? _category;
  int _page = 0;

  @override
  Widget build(BuildContext context) {
    final categories = ref.watch(expenseCategoriesProvider).valueOrNull ?? const <ExpenseCategory>[];
    final names = {for (final c in categories) c.id: c.name};
    final query = (categoryId: _category, page: _page);
    return RefreshIndicator(
      onRefresh: () async {
        ref.invalidate(expensesProvider);
        ref.invalidate(expenseCategoriesProvider);
        await ref.read(expensesProvider(query).future);
      },
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
        children: staggered([
          ...widget.header,
          if (widget.canWrite) ...[const AddExpenseScreen(embedded: true), const SizedBox(height: 16)],
          Row(children: [
            const Expanded(
              child: Text('History',
                  style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
            ),
            SizedBox(
              width: 150,
              child: DropdownButtonFormField<String?>(
                initialValue: _category,
                isExpanded: true,
                isDense: true,
                style: Theme.of(context).textTheme.bodyMedium?.copyWith(fontSize: 12.5, color: AppColors.text),
                items: [
                  const DropdownMenuItem(value: null, child: Text('All categories')),
                  for (final c in categories) DropdownMenuItem(value: c.id, child: Text(c.name)),
                ],
                onChanged: (v) => setState(() {
                  _category = v;
                  _page = 0;
                }),
              ),
            ),
          ]),
          const SizedBox(height: 10),
          AsyncBodyInline<ExpensePage>(
            value: ref.watch(expensesProvider(query)),
            onRetry: () => ref.invalidate(expensesProvider),
            data: (found) => found.rows.items.isEmpty
                ? const AppCard(child: Text('No expenses recorded.', style: TextStyle(color: AppColors.textMuted)))
                : Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    AppCard(
                      padding: EdgeInsets.zero,
                      child: SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          const _ExpenseRow.header(),
                          for (final e in found.rows.items)
                            _ExpenseRow(
                              date: shortDayLabel(e.expenseDate),
                              category: names[e.categoryId] ?? 'Expense',
                              recurring: e.recurring,
                              vendor: e.vendor ?? '',
                              amount: e.amountPaise,
                              onInvoice: e.hasInvoice ? () => _openInvoice(context, ref, e) : null,
                              onLongPress: widget.canWrite ? () => _delete(context, ref, e) : null,
                            ),
                          _ExpenseRow.total(found.totalPaise),
                        ]),
                      ),
                    ),
                    Pager(page: found.rows, onPage: (p) => setState(() => _page = p)),
                  ]),
          ),
          const SizedBox(height: 8),
          if (widget.canWrite)
            const Text('Long-press an expense to delete it with a reason.',
                style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
          const SizedBox(height: 12),
          const AdStrip(placement: AdPlacement.bottom, screen: 'EXPENSES'),
        ]),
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

const _expenseCols = [96.0, 170.0, 130.0, 100.0, 40.0];

class _ExpenseRow extends StatelessWidget {
  const _ExpenseRow({
    required this.date,
    required this.category,
    required this.vendor,
    required this.amount,
    this.recurring = false,
    this.onInvoice,
    this.onLongPress,
  }) : _kind = 0;
  const _ExpenseRow.header()
      : date = '',
        category = '',
        vendor = '',
        amount = 0,
        recurring = false,
        onInvoice = null,
        onLongPress = null,
        _kind = 1;
  const _ExpenseRow.total(this.amount)
      : date = '',
        category = '',
        vendor = '',
        recurring = false,
        onInvoice = null,
        onLongPress = null,
        _kind = 2;

  final String date;
  final String category;
  final String vendor;
  final int amount;
  final bool recurring;
  final VoidCallback? onInvoice;
  final VoidCallback? onLongPress;
  final int _kind;

  @override
  Widget build(BuildContext context) {
    Widget cell(int i, Widget c, {bool end = false}) =>
        SizedBox(width: _expenseCols[i], child: Align(alignment: end ? Alignment.centerRight : Alignment.centerLeft, child: c));
    const head = TextStyle(fontFamily: AppFonts.mono, fontSize: 10.5, letterSpacing: 0.6, color: AppColors.textMuted);
    const body = TextStyle(fontSize: 13, color: AppColors.text);
    final List<Widget> cells = switch (_kind) {
      1 => [
          cell(0, const Text('DATE', style: head)),
          cell(1, const Text('CATEGORY', style: head)),
          cell(2, const Text('VENDOR', style: head)),
          cell(3, const Text('AMOUNT', style: head), end: true),
          cell(4, const SizedBox()),
        ],
      2 => [
          cell(0, const Text('Total shown', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700))),
          cell(1, const SizedBox()),
          cell(2, const SizedBox()),
          cell(3, AmountText(amount, fontSize: 13, fontWeight: FontWeight.w700, animate: false), end: true),
          cell(4, const SizedBox()),
        ],
      _ => [
          cell(0, Text(date, style: body)),
          cell(
              1,
              Row(mainAxisSize: MainAxisSize.min, children: [
                Flexible(child: Text(category, style: body, overflow: TextOverflow.ellipsis)),
                if (recurring) ...[const SizedBox(width: 6), const TagChip('Recurring')],
              ])),
          cell(2, Text(vendor, style: body, overflow: TextOverflow.ellipsis)),
          cell(3, AmountText(amount, fontSize: 13, fontWeight: FontWeight.w600, animate: false), end: true),
          cell(
              4,
              onInvoice == null
                  ? const SizedBox()
                  : IconButton(
                      tooltip: 'View invoice',
                      visualDensity: VisualDensity.compact,
                      icon: const Icon(LucideIcons.paperclip, size: 16),
                      onPressed: onInvoice,
                    ),
              end: true),
        ],
    };
    return InkWell(
      onLongPress: onLongPress,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
        decoration: BoxDecoration(
          color: _kind == 2 ? const Color(0xFFF6F8F7) : null,
          border: const Border(bottom: BorderSide(color: Color(0xFFEDF1EE))),
        ),
        child: Row(children: cells),
      ),
    );
  }
}

class _RecurringTab extends ConsumerWidget {
  const _RecurringTab({super.key, required this.header, required this.canWrite});
  final List<Widget> header;
  final bool canWrite;

  Future<void> _stop(BuildContext context, WidgetRef ref, RecurringExpense e) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text('Stop "${e.title}"?'),
        content: const Text('No more expenses will be posted for it. The ones already posted stay.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Stop')),
        ],
      ),
    );
    if (ok != true || !context.mounted) return;
    await runWithToast(context, () => ref.read(accountingRepositoryProvider).stopRecurring(e.id));
    if (context.mounted) ref.invalidate(recurringProvider);
  }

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
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
          children: staggered([
            ...header,
            if (list.isEmpty)
              const AppCard(child: Text('No recurring expenses.', style: TextStyle(color: AppColors.textMuted)))
            else
              AppCard(
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
                child: Column(children: [
                  for (var i = 0; i < list.length; i++)
                    Container(
                      padding: const EdgeInsets.symmetric(vertical: 12),
                      decoration: i == 0
                          ? null
                          : const BoxDecoration(border: Border(top: BorderSide(color: AppColors.border, width: 0.8))),
                      child: Row(children: [
                        Expanded(
                          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                            Text(list[i].title,
                                style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: AppColors.text)),
                            const SizedBox(height: 2),
                            Text('${scheduleLabel(list[i].cronExpression)}${list[i].active ? '' : ' · paused'}',
                                style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
                          ]),
                        ),
                        AmountText(list[i].amountPaise, fontSize: 14, fontWeight: FontWeight.w600, alwaysShowPaise: true),
                        if (canWrite)
                          IconButton(
                            tooltip: 'Stop',
                            icon: const Icon(LucideIcons.circleStop, size: 20, color: AppColors.textMuted),
                            onPressed: () => _stop(context, ref, list[i]),
                          ),
                      ]),
                    ),
                ]),
              ),
            const SizedBox(height: 14),
            if (canWrite)
              PressScale(
                child: FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: AppColors.ink, minimumSize: const Size.fromHeight(50)),
                  onPressed: () =>
                      Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => const AddRecurringScreen())),
                  icon: const Icon(LucideIcons.plus, size: 18),
                  label: const Text('Add recurring expense'),
                ),
              ),
            const SizedBox(height: 12),
            const AdStrip(placement: AdPlacement.bottom, screen: 'EXPENSES'),
          ]),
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
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: const Color(0xFFF9E1DD),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: AppColors.danger.withValues(alpha: 0.25)),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Icon(LucideIcons.triangleAlert, color: AppColors.danger, size: 18),
        const SizedBox(width: 10),
        Expanded(
          child: Text.rich(
            TextSpan(children: [
              TextSpan(text: 'Over budget this month: $names. ', style: const TextStyle(fontWeight: FontWeight.w700)),
              const TextSpan(text: 'Advisory only: saving is not blocked.'),
            ]),
            style: const TextStyle(color: Color(0xFF8E2B21), fontSize: 13, height: 1.4),
          ),
        ),
      ]),
    );
  }
}
