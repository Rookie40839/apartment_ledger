import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/page_header.dart';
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

    // DS3 (RES-03): no ads on this screen (DS2), and no "pay part of the amount" toggle:
    // the server creates orders for the outstanding amount only.
    return ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 24), children: [
      PageHeader(
        title: bill.isPayable ? 'Make payment' : 'Bill',
        subtitle: bill.isPayable
            ? 'Secure payment through our partner. Your bill updates once the payment clears.'
            : null,
      ),
      Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              const Expanded(child: EyebrowLabel('Bill details')),
              StatusChip(bill.status),
            ]),
            const SizedBox(height: 10),
            _Row('Period', Text(monthLabel(bill.billingMonth))),
            if (bill.description != null && bill.description!.isNotEmpty) _Row('For', Text(bill.description!)),
            _Row('Base', AmountText(bill.baseAmountPaise, fontSize: 14)),
            if (bill.lateFeePaise > 0) _Row('Late fee', AmountText(bill.lateFeePaise, fontSize: 14)),
            _Row('Total', AmountText(bill.totalPaise, fontSize: 14, fontWeight: FontWeight.w700)),
            _Row('Paid so far', AmountText(bill.amountPaidPaise, fontSize: 14)),
            const Divider(),
            _Row('Total payable',
                AmountText(bill.isPaid ? 0 : bill.outstandingPaise, fontSize: 20, fontWeight: FontWeight.w700)),
            _Row('Due date', Text(dateLabel(bill.dueDate))),
          ]),
        ),
      ),
      if (bill.isPayable) ...[
        const SizedBox(height: 12),
        const Card(
          child: Padding(
            padding: EdgeInsets.all(16),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              EyebrowLabel('Payment method'),
              SizedBox(height: 8),
              Row(children: [
                Icon(Icons.verified_user_outlined, size: 18, color: AppColors.action),
                SizedBox(width: 8),
                Text('Online · Razorpay', style: TextStyle(fontWeight: FontWeight.w600)),
              ]),
            ]),
          ),
        ),
      ],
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
  const _Row(this.label, this.value);
  final String label;
  final Widget value;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Row(children: [
        SizedBox(width: 120, child: Text(label, style: const TextStyle(color: AppColors.textMuted))),
        Expanded(child: Align(alignment: Alignment.centerLeft, child: value)),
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
        title: AmountText(p.amountPaise, fontSize: 15, fontWeight: FontWeight.w600, alwaysShowPaise: true),
        subtitle: Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod ?? '-'}'),
        trailing: p.hasReceipt
            ? TextButton(onPressed: _busy ? null : _receipt, child: Text(_busy ? '…' : 'Receipt'))
            : StatusChip(p.status),
      ),
    );
  }
}
