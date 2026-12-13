import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../dashboard_repository.dart';
import 'dues_repository.dart';
import 'dues_screen.dart';
import 'payment_controller.dart';

class BillDetailScreen extends ConsumerWidget {
  const BillDetailScreen({super.key, required this.billId});
  final String billId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    ref.listen<PaymentState>(paymentControllerProvider, (prev, next) {
      if (next.phase == PaymentPhase.paid && next.billId == billId) {
        ref.invalidate(billsProvider);
        ref.invalidate(paymentsProvider);
        ref.invalidate(ledgerProvider);
        ref.invalidate(residentDashboardProvider);
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Payment received. Thank you!')));
        ref.read(paymentControllerProvider.notifier).reset();
      }
    });

    final bills = ref.watch(billsProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Bill')),
      body: AsyncBody<List<Bill>>(
        value: bills,
        onRetry: () => ref.invalidate(billsProvider),
        data: (list) {
          final matches = list.where((b) => b.id == billId);
          if (matches.isEmpty) return const Center(child: Text('Bill not found.'));
          return _Detail(bill: matches.first);
        },
      ),
    );
  }
}

class _Detail extends ConsumerWidget {
  const _Detail({required this.bill});
  final Bill bill;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final pay = ref.watch(paymentControllerProvider);
    final mine = pay.billId == bill.id;
    final phase = mine ? pay.phase : PaymentPhase.idle;
    // One payment at a time across the whole app.
    final busy = pay.phase == PaymentPhase.creatingOrder ||
        pay.phase == PaymentPhase.checkout ||
        pay.phase == PaymentPhase.pending;

    final payments = ref.watch(paymentsProvider).valueOrNull
            ?.where((p) => p.billId == bill.id).toList() ??
        const <Payment>[];

    return ListView(padding: const EdgeInsets.all(16), children: [
      Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
        Text(monthLabel(bill.billingMonth), style: Theme.of(context).textTheme.titleLarge),
        StatusChip(bill.status),
      ]),
      if (bill.description != null && bill.description!.isNotEmpty) ...[
        const SizedBox(height: 4),
        Text(bill.description!),
      ],
      const SizedBox(height: 16),
      Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(children: [
            _Row('Maintenance', formatPaise(bill.baseAmountPaise)),
            if (bill.lateFeePaise > 0) _Row('Late fee', formatPaise(bill.lateFeePaise)),
            _Row('Total', formatPaise(bill.totalPaise), bold: true),
            _Row('Paid so far', formatPaise(bill.amountPaidPaise)),
            const Divider(),
            _Row('Outstanding', formatPaise(bill.isPaid ? 0 : bill.outstandingPaise), bold: true),
            _Row('Due date', dateLabel(bill.dueDate)),
          ]),
        ),
      ),
      const SizedBox(height: 16),
      if (phase == PaymentPhase.pending) ...[
        const Card(
          child: Padding(
            padding: EdgeInsets.all(16),
            child: Text('Your payment went through at the bank. We are waiting for confirmation, '
                'which usually takes a few seconds. Your bill will update by itself.'),
          ),
        ),
        const SizedBox(height: 8),
        OutlinedButton(
          onPressed: () => ref.read(paymentControllerProvider.notifier).refresh(),
          child: const Text('Refresh'),
        ),
      ] else if (bill.isPayable) ...[
        if (phase == PaymentPhase.failed) ErrorBanner(pay.error ?? 'The payment did not go through.'),
        FilledButton(
          onPressed: busy ? null : () => ref.read(paymentControllerProvider.notifier).pay(bill.id),
          child: Text(phase == PaymentPhase.creatingOrder || phase == PaymentPhase.checkout
              ? 'Opening payment…'
              : 'Pay ${formatPaise(bill.outstandingPaise)}'),
        ),
      ],
      if (payments.isNotEmpty) ...[
        const SizedBox(height: 24),
        Text('Payments', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        for (final p in payments) _PaymentTile(p),
      ],
    ]);
  }
}

class ErrorBanner extends StatelessWidget {
  const ErrorBanner(this.message, {super.key});
  final String message;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: Text(message, style: TextStyle(color: Theme.of(context).colorScheme.error)),
      );
}

class _Row extends StatelessWidget {
  const _Row(this.label, this.value, {this.bold = false});
  final String label;
  final String value;
  final bool bold;

  @override
  Widget build(BuildContext context) {
    final style = bold ? const TextStyle(fontWeight: FontWeight.w700) : null;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
        Text(label, style: style),
        Text(value, style: style),
      ]),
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
      final bytes = await ref.read(duesRepositoryProvider).receipt(widget.payment.id);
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
        title: Text(formatPaise(p.amountPaise)),
        subtitle: Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod ?? '-'}'),
        trailing: p.hasReceipt
            ? TextButton(onPressed: _busy ? null : _receipt, child: Text(_busy ? '…' : 'Receipt'))
            : StatusChip(p.status),
      ),
    );
  }
}
