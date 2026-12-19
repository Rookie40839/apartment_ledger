import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/theme.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../account/profile_repository.dart';
import 'dues_repository.dart';
import 'dues_screen.dart';
import 'pay_to_society_card.dart';
import 'submit_payment_screen.dart';
import 'utr_payment.dart';

class BillDetailScreen extends ConsumerWidget {
  const BillDetailScreen({super.key, required this.billId});
  final String billId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final bills = ref.watch(billsProvider);
    return Scaffold(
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
    final payments = ref.watch(paymentsProvider).valueOrNull
            ?.where((p) => p.billId == bill.id).toList() ??
        const <Payment>[];

    final details = bill.isPayable ? ref.watch(paymentDetailsProvider(bill.id)) : null;
    final flat = ref.watch(profileProvider).valueOrNull?.flatLabel?.split(' · ').first;
    final waiting = payments.where((p) => p.isWaiting).length;
    final d = details?.valueOrNull;
    final onSubmit = d != null && d.configured && d.payablePaise > 0 && waiting < maxPendingPerBill
        ? () => _submit(context, d.payablePaise)
        : null;

    // DS3 (RES-03): no ads on this screen (DS2).
    return RefreshIndicator(
      onRefresh: () async {
        ref.invalidate(paymentsProvider);
        ref.invalidate(paymentDetailsProvider(bill.id));
        ref.invalidate(billsProvider);
        await ref.read(billsProvider.future);
      },
      child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
          children: staggered([
      PageHeader(
        eyebrow: 'Dues · Resident',
        title: bill.isPayable ? 'Make payment' : 'Bill',
        subtitle: bill.isPayable
            ? 'Pay your society directly, then enter the UTR. Your bill updates once the committee confirms it.'
            : null,
      ),
      AppCard(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              const Expanded(child: EyebrowLabel('Bill details')),
              StatusChip(bill.status),
            ]),
            const SizedBox(height: 10),
            if (flat != null) _Row('Flat', Text(flat)),
            if (bill.aptCode != null)
              _Row('Apartment code',
                  Text(bill.aptCode!, style: const TextStyle(fontFamily: AppFonts.mono, fontWeight: FontWeight.w500))),
            _Row('Period', Text('${monthLabel(bill.billingMonth)}${bill.description != null && bill.description!.isNotEmpty ? ' ${bill.description!.toLowerCase()}' : ''}')),
            _Row('Base', AmountText(bill.baseAmountPaise, fontSize: 14)),
            if (bill.lateFeePaise > 0) _Row('Late fee', AmountText(bill.lateFeePaise, fontSize: 14)),
            _Row('Total', AmountText(bill.totalPaise, fontSize: 14, fontWeight: FontWeight.w700)),
            _Row('Paid so far', AmountText(bill.amountPaidPaise, fontSize: 14)),
            if (bill.writtenOffPaise > 0) _Row('Written off', AmountText(bill.writtenOffPaise, fontSize: 14)),
            const Divider(),
            _Row('Due date', Text(dateLabel(bill.dueDate))),
            const Padding(padding: EdgeInsets.symmetric(vertical: 6), child: Divider()),
            _Row('Total payable',
                AmountText(bill.isPaid ? 0 : bill.outstandingPaise, fontSize: 22, fontWeight: FontWeight.w700),
                strong: true),
          ]),
      ),
      if (details != null) ...[
        const SizedBox(height: 12),
        details.when(
          skipLoadingOnRefresh: true,
          data: (d) => PayToSocietyCard(details: d, waitingCount: waiting, onSubmit: onSubmit),
          loading: () => const Center(child: Padding(padding: EdgeInsets.all(16), child: CircularProgressIndicator())),
          error: (e, _) => Column(children: [
            ErrorBanner(e is ApiError ? e.message : 'Could not load the payment details.'),
            OutlinedButton(
              onPressed: () => ref.invalidate(paymentDetailsProvider(bill.id)),
              child: const Text('Try again'),
            ),
          ]),
        ),
      ],
      if (payments.isNotEmpty) ...[
        const SizedBox(height: 24),
        Text('Payments', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        for (final p in payments) _PaymentTile(p, onSubmitAgain: p.submittedAt == null ? null : onSubmit),
      ],
    ])),
    );
  }

  Future<void> _submit(BuildContext context, int payablePaise) async {
    final messenger = ScaffoldMessenger.of(context);
    final sent = await Navigator.of(context).push<bool>(
        MaterialPageRoute(
            builder: (_) => SubmitPaymentScreen(
                bills: [BillToPay(id: bill.id, billingMonth: bill.billingMonth, payablePaise: payablePaise)])));
    if (sent == true) {
      messenger.showSnackBar(const SnackBar(content: Text('Submitted. Your committee will confirm it.')));
    }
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

/// A label on the left and its value on the right, as in the prototype's bill card.
class _Row extends StatelessWidget {
  const _Row(this.label, this.value, {this.strong = false});
  final String label;
  final Widget value;
  final bool strong;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Row(children: [
        Expanded(
          child: Text(label,
              style: strong
                  ? const TextStyle(fontWeight: FontWeight.w700, color: AppColors.text)
                  : const TextStyle(color: AppColors.textMuted, fontSize: 13.5)),
        ),
        DefaultTextStyle.merge(
          style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 13.5, color: AppColors.text),
          child: value,
        ),
      ]),
    );
  }
}

class _PaymentTile extends ConsumerStatefulWidget {
  const _PaymentTile(this.payment, {this.onSubmitAgain});
  final Payment payment;
  final VoidCallback? onSubmitAgain; // only used for a rejected payment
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
        subtitle: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text([dateLabel(p.paymentDate), p.paymentMethod ?? '-', if (p.referenceId != null) p.referenceId!].join(' · ')),
          if (p.hasReceipt && p.reviewedAt != null)
            Text('Confirmed by your committee, ${dateTimeLabel(p.reviewedAt!)}'),
          if (p.isRejected) ...[
            Text('Rejected: ${p.rejectionReason}', style: const TextStyle(color: AppColors.danger)),
            if (widget.onSubmitAgain != null)
              TextButton(
                style: TextButton.styleFrom(padding: EdgeInsets.zero),
                onPressed: widget.onSubmitAgain,
                child: const Text('Submit again'),
              ),
          ],
        ]),
        trailing: p.hasReceipt
            ? TextButton(onPressed: _busy ? null : _receipt, child: Text(_busy ? '…' : 'Receipt'))
            : StatusChip(p.status),
      ),
    );
  }
}
