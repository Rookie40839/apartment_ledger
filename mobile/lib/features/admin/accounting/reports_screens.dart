import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../resident/dues/dues_repository.dart' show LedgerEntry;
import '../../resident/dues/dues_screen.dart' show dateLabel;
import 'accounting_repository.dart';
import 'export_file.dart';
import '../../../shared/chrome.dart';

/// Account codes arrive as e.g. SOCIETY_BANK; show them as "Society bank".
String accountLabel(String code) {
  if (code == 'WRITE_OFF') return 'Dues written off';
  final words = code.toLowerCase().split('_').where((w) => w.isNotEmpty).toList();
  if (words.isEmpty) return code;
  final text = words.join(' ');
  return text[0].toUpperCase() + text.substring(1);
}

class _Refreshable extends StatelessWidget {
  const _Refreshable({required this.onRefresh, required this.children});
  final Future<void> Function() onRefresh;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => RefreshIndicator(
        onRefresh: onRefresh,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(16),
          children: children,
        ),
      );
}

class _AmountRow extends StatelessWidget {
  const _AmountRow(this.label, this.paise, {this.bold = false});
  final String label;
  final int paise;
  final bool bold;

  @override
  Widget build(BuildContext context) {
    final style = bold ? const TextStyle(fontWeight: FontWeight.w700) : null;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(children: [
        Expanded(child: Text(label, style: style)),
        Text(formatPaise(paise), style: style),
      ]),
    );
  }
}

class _Section extends StatelessWidget {
  const _Section(this.title, this.rows);
  final String title;
  final Map<String, int> rows;

  @override
  Widget build(BuildContext context) => Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(title, style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 8),
            if (rows.isEmpty) const Text('Nothing recorded.', style: TextStyle(color: AppColors.neutral500)),
            for (final e in rows.entries) _AmountRow(accountLabel(e.key), e.value),
          ]),
        ),
      );
}

class TrialBalanceScreen extends ConsumerWidget {
  const TrialBalanceScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Trial balance')),
      body: AsyncBody<TrialBalance>(
        value: ref.watch(trialBalanceProvider),
        onRetry: () => ref.invalidate(trialBalanceProvider),
        data: (t) => _Refreshable(
          onRefresh: () async {
            ref.invalidate(trialBalanceProvider);
            await ref.read(trialBalanceProvider.future);
          },
          children: [
            _Section('Account balances', t.balances),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(children: [
                  _AmountRow('Total debits', t.totalDebits, bold: true),
                  _AmountRow('Total credits', t.totalCredits, bold: true),
                  const SizedBox(height: 4),
                  Align(
                    alignment: Alignment.centerLeft,
                    child: Text(t.balanced ? 'Books are balanced.' : 'Debits and credits do not match.',
                        style: TextStyle(color: t.balanced ? AppColors.accent : const Color(0xFFDC2626))),
                  ),
                ]),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class BalanceSheetScreen extends ConsumerWidget {
  const BalanceSheetScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Balance sheet'), actions: const [
        ExportButtons(path: '/reports/balance-sheet', name: 'balance-sheet'),
      ]),
      body: AsyncBody<BalanceSheet>(
        value: ref.watch(balanceSheetProvider),
        onRetry: () => ref.invalidate(balanceSheetProvider),
        data: (b) => _Refreshable(
          onRefresh: () async {
            ref.invalidate(balanceSheetProvider);
            await ref.read(balanceSheetProvider.future);
          },
          children: [
            _Section('Assets', b.assets),
            _AmountRow('Total assets', b.assetsTotal, bold: true),
            const SizedBox(height: 8),
            _Section('Liabilities and equity', b.liabilities),
            _AmountRow('Total liabilities and equity', b.liabilitiesTotal, bold: true),
            const SizedBox(height: 8),
            Text(b.balanced ? 'Balanced.' : 'Assets and liabilities do not match.',
                style: TextStyle(color: b.balanced ? AppColors.accent : const Color(0xFFDC2626))),
          ],
        ),
      ),
    );
  }
}

/// P&L needs a date range; it is fetched here rather than via a provider so the range can change.
class ProfitLossScreen extends ConsumerStatefulWidget {
  const ProfitLossScreen({super.key});
  @override
  ConsumerState<ProfitLossScreen> createState() => _ProfitLossScreenState();
}

class _ProfitLossScreenState extends ConsumerState<ProfitLossScreen> {
  static final _iso = DateFormat('yyyy-MM-dd');
  late DateTimeRange _range = () {
    final now = DateTime.now();
    return DateTimeRange(start: DateTime(now.year, now.month, 1), end: DateTime(now.year, now.month, now.day));
  }();
  late Future<ProfitAndLoss> _future = _load();

  Future<ProfitAndLoss> _load() =>
      ref.read(accountingRepositoryProvider).profitAndLoss(_iso.format(_range.start), _iso.format(_range.end));

  Future<void> _pick() async {
    final r = await showDateRangePicker(
        context: context, firstDate: DateTime(2020), lastDate: DateTime.now(), initialDateRange: _range);
    if (r != null) {
      setState(() {
        _range = r;
        _future = _load();
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final fmt = DateFormat('d MMM y');
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Profit and loss'), actions: [
        ExportButtons(
          path: '/reports/pnl',
          name: 'profit-and-loss',
          query: 'from=${_iso.format(_range.start)}&to=${_iso.format(_range.end)}',
        ),
      ]),
      body: Column(children: [
        ListTile(
          title: Text('${fmt.format(_range.start)} – ${fmt.format(_range.end)}'),
          trailing: const Icon(Icons.date_range),
          onTap: _pick,
        ),
        Expanded(
          child: FutureBuilder<ProfitAndLoss>(
            future: _future,
            builder: (context, snap) {
              if (snap.connectionState != ConnectionState.done) return const Center(child: CircularProgressIndicator());
              if (snap.hasError) {
                return Center(
                  child: Column(mainAxisSize: MainAxisSize.min, children: [
                    Text(_message(snap.error), textAlign: TextAlign.center),
                    const SizedBox(height: 12),
                    OutlinedButton(onPressed: () => setState(() => _future = _load()), child: const Text('Retry')),
                  ]),
                );
              }
              final p = snap.data!;
              return ListView(padding: const EdgeInsets.all(16), children: [
                _Section('Income', p.incomeBreakdown),
                _AmountRow('Total income', p.incomePaise, bold: true),
                const SizedBox(height: 8),
                _Section('Expenses', p.expenseBreakdown),
                _AmountRow('Total expenses', p.expensePaise, bold: true),
                const Divider(height: 24),
                _AmountRow(p.surplusPaise >= 0 ? 'Surplus' : 'Deficit', p.surplusPaise.abs(), bold: true),
                if (p.basis != null) ...[
                  const SizedBox(height: 12),
                  Text(p.basis!, style: Theme.of(context).textTheme.bodySmall),
                ],
              ]);
            },
          ),
        ),
      ]),
    );
  }

  String _message(Object? e) => e is ApiError ? e.message : 'Something went wrong.';
}

class DefaultersScreen extends ConsumerWidget {
  const DefaultersScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Defaulters'), actions: const [
        ExportButtons(path: '/reports/defaulters', name: 'defaulters'),
      ]),
      body: AsyncBody<List<DefaulterRow>>(
        value: ref.watch(defaultersProvider),
        onRetry: () => ref.invalidate(defaultersProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(defaultersProvider);
            await ref.read(defaultersProvider.future);
          },
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No one has unpaid bills.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.all(16),
                  itemCount: list.length,
                  itemBuilder: (_, i) {
                    final d = list[i];
                    return Card(
                      child: ListTile(
                        title: Text(d.flatCode),
                        subtitle: Text('${d.unpaidBills} unpaid ${d.unpaidBills == 1 ? 'bill' : 'bills'}'),
                        trailing: Text(formatPaise(d.totalDuePaise), style: Theme.of(context).textTheme.titleMedium),
                        onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(
                            builder: (_) => FlatLedgerScreen(flatId: d.flatId, flatCode: d.flatCode))),
                      ),
                    );
                  },
                ),
        ),
      ),
    );
  }
}

class CollectionsScreen extends ConsumerWidget {
  const CollectionsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Collections'), actions: const [
        ExportButtons(path: '/reports/collections', name: 'collections'),
      ]),
      body: AsyncBody<List<CollectionRow>>(
        value: ref.watch(collectionsProvider),
        onRetry: () => ref.invalidate(collectionsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(collectionsProvider);
            await ref.read(collectionsProvider.future);
          },
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No payments collected yet.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.all(16),
                  itemCount: list.length,
                  itemBuilder: (_, i) {
                    final c = list[i];
                    return Card(
                      child: ListTile(
                        title: Text(c.flatCode),
                        subtitle: Text('${c.paymentsCount} ${c.paymentsCount == 1 ? 'payment' : 'payments'}'
                            '${c.lastPaymentDate == null ? '' : ' · last ${dateLabel(c.lastPaymentDate)}'}'
                            '${c.fromCreditPaise == 0 ? '' : '\nPaid from credit ${formatPaise(c.fromCreditPaise)}'}'),
                        trailing: Text(formatPaise(c.collectedPaise), style: Theme.of(context).textTheme.titleMedium),
                        onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(
                            builder: (_) => FlatLedgerScreen(flatId: c.flatId, flatCode: c.flatCode))),
                      ),
                    );
                  },
                ),
        ),
      ),
    );
  }
}

class FlatLedgerScreen extends ConsumerWidget {
  const FlatLedgerScreen({super.key, required this.flatId, required this.flatCode});
  final String flatId;
  final String flatCode;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: Text('Flat $flatCode')),
      body: AsyncBody<List<LedgerEntry>>(
        value: ref.watch(flatLedgerProvider(flatId)),
        onRetry: () => ref.invalidate(flatLedgerProvider(flatId)),
        data: (entries) => entries.isEmpty
            ? const Center(child: Text('No entries yet.'))
            : ListView.separated(
                padding: const EdgeInsets.all(16),
                itemCount: entries.length,
                separatorBuilder: (_, __) => const Divider(height: 1),
                itemBuilder: (_, i) {
                  final e = entries[i];
                  final credit = e.creditPaise > 0;
                  return ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(e.description.isEmpty ? (credit ? 'Payment' : 'Charge') : e.description),
                    subtitle: Text('${dateLabel(e.date)} · Balance ${formatPaise(e.runningBalancePaise)}'),
                    trailing: Text('${credit ? '+' : '-'}${formatPaise(credit ? e.creditPaise : e.debitPaise)}',
                        style: TextStyle(fontWeight: FontWeight.w600, color: credit ? AppColors.accent : AppColors.neutral900)),
                  );
                },
              ),
      ),
    );
  }
}
