import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../resident/dues/dues_repository.dart';
import '../../resident/dues/dues_screen.dart' show DuesFilter, StatusChip, dateLabel, duesFilterMatches, monthLabel;
import 'billing_repository.dart';
import 'generate_bills_screen.dart';
import 'record_payment_screen.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/dark_pill_fab.dart';
import '../../../shared/filter_chips.dart';

void _refreshAll(WidgetRef ref) {
  ref.invalidate(adminBillsProvider);
  ref.invalidate(adminPaymentsProvider);
  ref.invalidate(flaggedPaymentsProvider);
}

class BillingScreen extends ConsumerWidget {
  const BillingScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    return DefaultTabController(
      length: 2,
      child: Scaffold(
        // DS4 (ADM-04): the shell's top bar carries the title; this bar holds only the tabs.
        appBar: AppBar(
          toolbarHeight: 0,
          bottom: const TabBar(tabs: [Tab(text: 'Bills'), Tab(text: 'Payments')]),
        ),
        floatingActionButton: canWrite
            ? DarkPillFab(
                onPressed: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(builder: (_) => const GenerateBillsScreen()),
                ),
                label: 'Generate bills',
              )
            : null,
        body: TabBarView(children: [_BillsTab(canWrite: canWrite), _PaymentsTab(canWrite: canWrite)]),
      ),
    );
  }
}

const _filters = [('ALL', 'All'), ('DUE', 'Due'), ('OVERDUE', 'Overdue'), ('PAID', 'Paid'), ('VOID', 'Void')];

/// DS4 (ADM-04): Due is every unpaid bill; Overdue is the unpaid ones past their due date
/// (or marked OVERDUE), the same rule as the resident's dues.
bool adminBillMatches(Bill b, String filter, DateTime today) => switch (filter) {
      'DUE' => b.isPayable,
      'OVERDUE' => duesFilterMatches(b, DuesFilter.overdue, today),
      'PAID' => b.isPaid,
      'VOID' => b.status == 'VOID' || b.status == 'CANCELLED',
      _ => true,
    };

class _BillsTab extends ConsumerStatefulWidget {
  const _BillsTab({required this.canWrite});
  final bool canWrite;
  @override
  ConsumerState<_BillsTab> createState() => _BillsTabState();
}

class _BillsTabState extends ConsumerState<_BillsTab> {
  String _filter = 'DUE';
  String _search = '';

  @override
  Widget build(BuildContext context) {
    return Column(children: [
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
        child: TextField(
          decoration: const InputDecoration(prefixIcon: Icon(Icons.search), hintText: 'Search by flat'),
          onChanged: (v) => setState(() => _search = v.trim().toLowerCase()),
        ),
      ),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
        child: FilterChips<String>(
          options: _filters,
          selected: _filter,
          onSelected: (v) => setState(() => _filter = v),
        ),
      ),
      Expanded(
        child: AsyncBody<List<Bill>>(
          value: ref.watch(adminBillsProvider),
          onRetry: () => ref.invalidate(adminBillsProvider),
          data: (all) {
            final list = [
              for (final b in all)
                if (adminBillMatches(b, _filter, DateTime.now()) && (_search.isEmpty || (b.aptCode ?? '').toLowerCase().contains(_search))) b,
            ];
            return RefreshIndicator(
              onRefresh: () async {
                ref.invalidate(adminBillsProvider);
                await ref.read(adminBillsProvider.future);
              },
              child: list.isEmpty
                  ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No bills match.'))])
                  : ListView.builder(
                      physics: const AlwaysScrollableScrollPhysics(),
                      padding: const EdgeInsets.fromLTRB(16, 0, 16, 88),
                      itemCount: list.length,
                      itemBuilder: (_, i) => _BillTile(bill: list[i], canWrite: widget.canWrite),
                    ),
            );
          },
        ),
      ),
    ]);
  }
}

class _BillTile extends ConsumerWidget {
  const _BillTile({required this.bill, required this.canWrite});
  final Bill bill;
  final bool canWrite;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Card(
      child: ListTile(
        title: Text('${bill.aptCode ?? 'Flat'} · ${monthLabel(bill.billingMonth)}'),
        subtitle: Text(bill.isPaid ? 'Paid in full' : 'Due ${dateLabel(bill.dueDate)}'),
        trailing: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            AmountText(bill.isPaid ? bill.totalPaise : bill.outstandingPaise, fontSize: 15, fontWeight: FontWeight.w600),
            const SizedBox(height: 4),
            StatusChip(bill.status),
          ],
        ),
        onTap: () => _actions(context, ref),
      ),
    );
  }

  void _actions(BuildContext context, WidgetRef ref) {
    final canVoid = canWrite && bill.status != 'VOID' && bill.status != 'CANCELLED' && !bill.isPaid;
    final canWaive = canVoid && bill.lateFeePaise > 0;
    showModalBottomSheet<void>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(
            title: Text('${bill.aptCode ?? 'Flat'} · ${monthLabel(bill.billingMonth)}'),
            subtitle: Text('Total ${formatPaise(bill.totalPaise)} · paid ${formatPaise(bill.amountPaidPaise)}'
                '${bill.lateFeePaise > 0 ? ' · late fee ${formatPaise(bill.lateFeePaise)}' : ''}'),
          ),
          if (canWrite && bill.isPayable)
            ListTile(
              leading: const Icon(Icons.payments_outlined),
              title: const Text('Record payment'),
              onTap: () {
                Navigator.pop(ctx);
                Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => RecordPaymentScreen(bill: bill)));
              },
            ),
          if (canWaive)
            ListTile(
              leading: const Icon(Icons.money_off),
              title: const Text('Waive late fee'),
              onTap: () {
                Navigator.pop(ctx);
                _withReason(context, ref, 'Waive late fee', 'Waive', (r) => ref.read(billingRepositoryProvider).waiveLateFee(bill.id, r));
              },
            ),
          if (canVoid)
            ListTile(
              leading: const Icon(Icons.block, color: Color(0xFFDC2626)),
              title: const Text('Void bill'),
              onTap: () {
                Navigator.pop(ctx);
                _withReason(context, ref, 'Void this bill?', 'Void', (r) => ref.read(billingRepositoryProvider).voidBill(bill.id, r));
              },
            ),
        ]),
      ),
    );
  }

  Future<void> _withReason(
      BuildContext context, WidgetRef ref, String title, String confirm, Future<void> Function(String) action) async {
    final v = await promptFields(context, title: title, labels: const ['Reason (required)'], confirm: confirm);
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('A reason is required.')));
      return;
    }
    final ok = await runWithToast(context, () => action(v[0]));
    if (ok) _refreshAll(ref);
  }
}

class _PaymentsTab extends ConsumerWidget {
  const _PaymentsTab({required this.canWrite});
  final bool canWrite;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final flagged = ref.watch(flaggedPaymentsProvider).valueOrNull ?? const <Payment>[];
    return AsyncBody<List<Payment>>(
      value: ref.watch(adminPaymentsProvider),
      onRetry: () => ref.invalidate(adminPaymentsProvider),
      data: (all) {
        // Flagged ones appear once, in the review section, not again in the list below.
        final list = [for (final p in all) if (p.status != 'FLAGGED') p];
        return RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(flaggedPaymentsProvider);
            ref.invalidate(adminPaymentsProvider);
            await ref.read(adminPaymentsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.all(16),
            children: [
              if (flagged.isNotEmpty) ...[
                Text('Needs review (${flagged.length})', style: Theme.of(context).textTheme.titleMedium),
                const Padding(
                  padding: EdgeInsets.only(top: 4, bottom: 8),
                  child: Text('Recorded within 5 minutes of an identical payment on the same bill. '
                      'Confirm only if the money really came in twice.'),
                ),
                for (final p in flagged) FlaggedPaymentTile(payment: p, canWrite: canWrite),
                const Divider(height: 32),
              ],
              if (list.isEmpty)
                const Padding(padding: EdgeInsets.only(top: 80), child: Center(child: Text('No payments yet.')))
              else
                for (final p in list) _PaymentTile(p),
            ],
          ),
        );
      },
    );
  }
}

/// One payment awaiting review, with Confirm and Reject for roles that can write.
class FlaggedPaymentTile extends ConsumerWidget {
  const FlaggedPaymentTile({super.key, required this.payment, required this.canWrite});
  final Payment payment;
  final bool canWrite;

  Future<void> _confirm(BuildContext context, WidgetRef ref) async {
    final p = payment;
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Confirm this payment?'),
        content: Text('${formatPaise(p.amountPaise)} from ${p.aptCode ?? 'the flat'} will be applied to the bill '
            'and recorded in the books.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Confirm')),
        ],
      ),
    );
    if (ok != true || !context.mounted) return;
    if (await runWithToast(context, () => ref.read(billingRepositoryProvider).confirmPayment(p.id))) {
      _refreshAll(ref);
    }
  }

  Future<void> _reject(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context, title: 'Reject this payment?', labels: const ['Why (required)'], confirm: 'Reject');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('A note is required.')));
      return;
    }
    if (await runWithToast(context, () => ref.read(billingRepositoryProvider).rejectPayment(payment.id, v[0]))) {
      _refreshAll(ref);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final p = payment;
    return Card(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 8, 4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('${p.aptCode ?? 'Flat'} · ${formatPaise(p.amountPaise)}', style: Theme.of(context).textTheme.titleMedium),
          Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod ?? '-'}'
              '${p.referenceId != null ? ' · Ref ${p.referenceId}' : ''}'),
          if (canWrite)
            Row(mainAxisAlignment: MainAxisAlignment.end, children: [
              TextButton(onPressed: () => _reject(context, ref), child: const Text('Reject')),
              const SizedBox(width: 8),
              FilledButton.tonal(onPressed: () => _confirm(context, ref), child: const Text('Confirm')),
            ])
          else
            const Padding(padding: EdgeInsets.only(bottom: 8), child: StatusChip('FLAGGED')),
        ]),
      ),
    );
  }
}

class _PaymentTile extends ConsumerStatefulWidget {
  const _PaymentTile(this.payment);
  final Payment payment;
  @override
  ConsumerState<_PaymentTile> createState() => _PaymentTileState();
}

class _PaymentTileState extends ConsumerState<_PaymentTile> {
  bool _busy = false;

  Future<void> _receipt() async {
    if (_busy) return;
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final bytes = await ref.read(billingRepositoryProvider).receipt(widget.payment.id);
      await saveAndOpenPdf(bytes, 'receipt-${widget.payment.id}.pdf');
    } on ApiError catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.payment;
    return Card(
      child: ListTile(
        title: Text('${p.aptCode ?? 'Flat'} · ${formatPaise(p.amountPaise)}'),
        subtitle: Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod ?? '-'}'),
        trailing: p.hasReceipt
            ? TextButton(onPressed: _busy ? null : _receipt, child: Text(_busy ? '…' : 'Receipt'))
            : StatusChip(p.status),
      ),
    );
  }
}
