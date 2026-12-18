import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/filter_chips.dart';
import '../../../shared/page_header.dart';
import 'dues_repository.dart';
import 'pay_several_screen.dart';
import 'utr_payment.dart';

String monthLabel(String isoDate) {
  final d = DateTime.tryParse(isoDate);
  return d == null ? isoDate : DateFormat('MMMM y').format(d);
}

String dateLabel(String? iso) {
  final d = iso == null ? null : DateTime.tryParse(iso);
  return d == null ? '-' : DateFormat('d MMM y').format(d.toLocal());
}

String dateTimeLabel(DateTime at) => DateFormat('d MMM y, h:mm a').format(at.toLocal());

class StatusChip extends StatelessWidget {
  const StatusChip(this.status, {super.key});
  final String status;

  @override
  Widget build(BuildContext context) {
    final (label, color) = switch (status) {
      'PAID' || 'CONFIRMED' => ('Paid', AppColors.action),
      'OVERDUE' => ('Overdue', AppColors.danger),
      'PARTIALLY_PAID' => ('Part paid', const Color(0xFFD97706)),
      'VOID' || 'CANCELLED' => ('Void', AppColors.neutral500),
      'WRITTEN_OFF' => ('Written off', AppColors.neutral500),
      'SUBMITTED' => ('Waiting for confirmation', const Color(0xFFD97706)),
      'FAILED' => ('Rejected', AppColors.danger),
      'FLAGGED' => ('Under review', const Color(0xFFD97706)),
      'CREDITED' => ('Kept as credit', AppColors.action), // L2: its bill was paid meanwhile; this part went to credit
      _ => ('Due', AppColors.forest),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(12)),
      child: Text(label, style: TextStyle(color: color, fontSize: 12, fontWeight: FontWeight.w600)),
    );
  }
}

/// The line under a bill's month: what was written off matters more than the due date.
String billSubtitle(Bill b) => b.writtenOffPaise > 0
    ? 'Written off ${formatPaise(b.writtenOffPaise)}'
    : b.isPaid
        ? 'Paid in full'
        : 'Due ${dateLabel(b.dueDate)}';

/// DS3 (RES-02): the chips above the month table.
enum DuesFilter { all, paid, pending, overdue }

/// Whether [b] belongs under [f] on [today]. Overdue is unpaid past its due date (or marked
/// OVERDUE by the late-fee job); Pending is unpaid and not yet due. Void bills show under All only.
bool duesFilterMatches(Bill b, DuesFilter f, DateTime today) {
  final due = b.dueDate == null ? null : DateTime.tryParse(b.dueDate!);
  final day = DateTime(today.year, today.month, today.day);
  final overdue = b.isPayable && (b.status == 'OVERDUE' || (due != null && due.isBefore(day)));
  return switch (f) {
    DuesFilter.all => true,
    DuesFilter.paid => b.isPaid,
    DuesFilter.overdue => overdue,
    DuesFilter.pending => b.isPayable && !overdue,
  };
}

class DuesScreen extends ConsumerStatefulWidget {
  const DuesScreen({super.key});

  @override
  ConsumerState<DuesScreen> createState() => _DuesScreenState();
}

class _DuesScreenState extends ConsumerState<DuesScreen> {
  DuesFilter _filter = DuesFilter.all;

  Future<void> _paySeveral(List<BillToPay> bills) async {
    final messenger = ScaffoldMessenger.of(context);
    final sent =
        await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => PaySeveralScreen(bills: bills)));
    if (sent == true) {
      messenger.showSnackBar(const SnackBar(content: Text('Submitted. Your committee will confirm it.')));
    }
  }

  @override
  Widget build(BuildContext context) {
    final value = ref.watch(billsProvider);
    return Scaffold(
      body: AsyncBody<List<Bill>>(
        value: value,
        onRetry: () => ref.invalidate(billsProvider),
        data: (bills) {
          final credit = ref.watch(advanceBalanceProvider).valueOrNull ?? 0;
          final payments = ref.watch(paymentsProvider).valueOrNull ?? const <Payment>[];
          final outstanding = bills.where((b) => b.isPayable).fold<int>(0, (sum, b) => sum + b.outstandingPaise);
          final toPay = billsToPay(bills, payments);
          final shown = bills.where((b) => duesFilterMatches(b, _filter, DateTime.now())).toList();
          return RefreshIndicator(
            onRefresh: () async {
              ref.invalidate(advanceBalanceProvider);
              ref.invalidate(paymentsProvider);
              ref.invalidate(billsProvider);
              await ref.read(billsProvider.future);
            },
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
              children: [
                const AdStrip(placement: AdPlacement.top, screen: 'DUES'),
                const SizedBox(height: 6),
                const PageHeader(title: 'My dues', subtitle: 'Every bill for your flat, month by month.'),
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Row(children: [
                      Expanded(
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          const EyebrowLabel('Outstanding'),
                          const SizedBox(height: 6),
                          AmountText(outstanding,
                              fontSize: 28, color: outstanding > 0 ? AppColors.danger : AppColors.action),
                        ]),
                      ),
                      TextButton(onPressed: () => context.go('/resident/ledger'), child: const Text('Ledger')),
                    ]),
                  ),
                ),
                if (credit > 0) AdvanceCreditCard(balancePaise: credit),
                if (toPay.length > 1) ...[
                  const SizedBox(height: 8),
                  OutlinedButton(onPressed: () => _paySeveral(toPay), child: const Text('Pay several bills')),
                ],
                const SizedBox(height: 12),
                FilterChips<DuesFilter>(
                  options: const [
                    (DuesFilter.all, 'All'),
                    (DuesFilter.paid, 'Paid'),
                    (DuesFilter.pending, 'Pending'),
                    (DuesFilter.overdue, 'Overdue'),
                  ],
                  selected: _filter,
                  onSelected: (f) => setState(() => _filter = f),
                ),
                const SizedBox(height: 10),
                if (bills.isEmpty)
                  const Padding(padding: EdgeInsets.only(top: 80), child: Center(child: Text('No bills yet.')))
                else if (shown.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(top: 40),
                    child: Center(child: Text('No bills match this filter.', style: TextStyle(color: AppColors.textMuted))),
                  )
                else
                  Card(
                    child: Column(children: [
                      const Padding(
                        padding: EdgeInsets.fromLTRB(16, 12, 16, 6),
                        child: Row(children: [
                          Expanded(child: EyebrowLabel('Month')),
                          EyebrowLabel('Amount'),
                          SizedBox(width: 92, child: Align(alignment: Alignment.centerRight, child: EyebrowLabel('Status'))),
                        ]),
                      ),
                      for (final b in shown) ...[const Divider(height: 1), _BillRow(b, b.isPayable ? billSubmission(b.id, payments) : null)],
                    ]),
                  ),
              ],
            ),
          );
        },
      ),
    );
  }
}

/// Money the society holds for this flat beyond what it owes. Shown only when there is some.
class AdvanceCreditCard extends StatelessWidget {
  const AdvanceCreditCard({super.key, required this.balancePaise});
  final int balancePaise;

  @override
  Widget build(BuildContext context) {
    return Card(
      color: const Color(0xFFECFDF5),
      child: ListTile(
        leading: const Icon(Icons.savings_outlined, color: Color(0xFF047857)),
        title: Text('Credit ${formatPaise(balancePaise)}'),
        subtitle: const Text('Paid in advance. The committee applies it to your next bills, or can refund it.'),
      ),
    );
  }
}

class _BillRow extends StatelessWidget {
  const _BillRow(this.bill, this.submission);
  final Bill bill;
  final BillSubmission? submission;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: () => context.go('/resident/dues/bill/${bill.id}'),
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
        child: Row(children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(monthLabel(bill.billingMonth), style: const TextStyle(fontWeight: FontWeight.w600)),
              Text(billSubtitle(bill),
                  style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
              if (submission != null)
                Text(submission!.label,
                    style: TextStyle(
                        fontSize: 12, color: submission!.isWaiting ? const Color(0xFFD97706) : AppColors.danger)),
            ]),
          ),
          AmountText(bill.isPaid ? bill.totalPaise : bill.outstandingPaise, fontSize: 15, fontWeight: FontWeight.w600),
          SizedBox(width: 92, child: Align(alignment: Alignment.centerRight, child: StatusChip(bill.status))),
        ]),
      ),
    );
  }
}
