import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../resident/dues/dues_repository.dart';
import '../../resident/dues/dues_screen.dart' show StatusChip, dateLabel, monthLabel;
import 'billing_repository.dart';
import 'generate_bills_screen.dart';
import 'record_payment_screen.dart';

void _refreshAll(WidgetRef ref) {
  ref.invalidate(adminBillsProvider);
  ref.invalidate(adminPaymentsProvider);
}

class BillingScreen extends ConsumerWidget {
  const BillingScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    return DefaultTabController(
      length: 2,
      child: Scaffold(
        appBar: AppBar(
          title: const Text('Billing'),
          bottom: const TabBar(tabs: [Tab(text: 'Bills'), Tab(text: 'Payments')]),
        ),
        floatingActionButton: canWrite
            ? FloatingActionButton.extended(
                onPressed: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(builder: (_) => const GenerateBillsScreen()),
                ),
                icon: const Icon(Icons.add),
                label: const Text('Generate bills'),
              )
            : null,
        body: TabBarView(children: [_BillsTab(canWrite: canWrite), const _PaymentsTab()]),
      ),
    );
  }
}

const _filters = [('ALL', 'All'), ('DUE', 'Due'), ('PAID', 'Paid'), ('VOID', 'Void')];

bool _matches(Bill b, String filter) => switch (filter) {
      'DUE' => b.isPayable,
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
        child: Wrap(spacing: 8, children: [
          for (final (value, label) in _filters)
            ChoiceChip(label: Text(label), selected: _filter == value, onSelected: (_) => setState(() => _filter = value)),
        ]),
      ),
      Expanded(
        child: AsyncBody<List<Bill>>(
          value: ref.watch(adminBillsProvider),
          onRetry: () => ref.invalidate(adminBillsProvider),
          data: (all) {
            final list = [
              for (final b in all)
                if (_matches(b, _filter) && (_search.isEmpty || (b.aptCode ?? '').toLowerCase().contains(_search))) b,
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
            Text(formatPaise(bill.isPaid ? bill.totalPaise : bill.outstandingPaise),
                style: Theme.of(context).textTheme.titleMedium),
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
  const _PaymentsTab();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return AsyncBody<List<Payment>>(
      value: ref.watch(adminPaymentsProvider),
      onRetry: () => ref.invalidate(adminPaymentsProvider),
      data: (list) => RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(adminPaymentsProvider);
          await ref.read(adminPaymentsProvider.future);
        },
        child: list.isEmpty
            ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No payments yet.'))])
            : ListView.builder(
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.all(16),
                itemCount: list.length,
                itemBuilder: (_, i) => _PaymentTile(list[i]),
              ),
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
