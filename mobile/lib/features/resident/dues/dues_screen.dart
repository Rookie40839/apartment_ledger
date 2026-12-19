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
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../account/profile_repository.dart';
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
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(AppRadii.pill)),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Container(width: 5, height: 5, decoration: BoxDecoration(color: color, shape: BoxShape.circle)),
        const SizedBox(width: 5),
        Flexible(
          child: Text(label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(color: color, fontSize: 11, fontWeight: FontWeight.w600)),
        ),
      ]),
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
          final profile = ref.watch(profileProvider).valueOrNull;
          final aptCode = profile?.aptCode;
          final flat = profile?.flatLabel?.split(' · ').first;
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
              children: staggered([
                const PageHeader(
                  eyebrow: 'Dues · Resident',
                  title: 'My dues',
                  subtitle: 'Every bill for your flat, with its late fees and status.',
                ),
                const AdStrip(placement: AdPlacement.top, screen: 'DUES'),
                const SizedBox(height: 8),
                _OutstandingHero(
                  outstanding: outstanding,
                  aptCode: aptCode,
                  onPayAll: toPay.isEmpty
                      ? null
                      : toPay.length == 1
                          ? () => context.go('/resident/dues/bill/${toPay.first.id}')
                          : () => _paySeveral(toPay),
                  onLedger: () => context.go('/resident/ledger'),
                ),
                if (credit > 0) AdvanceCreditCard(balancePaise: credit),
                if (aptCode != null)
                  Padding(
                    padding: const EdgeInsets.only(top: 14),
                    child: Text(['Bills for $aptCode', if (flat != null) 'Flat $flat'].join(' · '),
                        style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
                  ),
                const SizedBox(height: 10),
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
                const SizedBox(height: 12),
                if (bills.isEmpty)
                  const Padding(padding: EdgeInsets.only(top: 80), child: Center(child: Text('No bills yet.')))
                else if (shown.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(top: 40),
                    child: Center(child: Text('No bills match this filter.', style: TextStyle(color: AppColors.textMuted))),
                  )
                else
                  _BillTable(bills: shown, payments: payments),
                const Padding(
                  padding: EdgeInsets.fromLTRB(4, 12, 4, 0),
                  child: Text(
                    'Payments go straight to your society. A bill shows as paid once your committee has '
                    'checked the UTR and confirmed it.',
                    style: TextStyle(fontSize: 12, color: AppColors.textMuted, height: 1.4),
                  ),
                ),
                const SizedBox(height: 12),
                const AdStrip(placement: AdPlacement.bottom, screen: 'DUES'),
              ]),
            ),
          );
        },
      ),
    );
  }
}

/// RES-02: the dark card with what is outstanding and a "Pay all due" button.
class _OutstandingHero extends StatelessWidget {
  const _OutstandingHero({required this.outstanding, this.aptCode, this.onPayAll, required this.onLedger});
  final int outstanding;
  final String? aptCode;
  final VoidCallback? onPayAll;
  final VoidCallback onLedger;

  @override
  Widget build(BuildContext context) {
    return Container(
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadii.card + 2),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF173B30), Color(0xFF0E2A22)],
        ),
        boxShadow: const [BoxShadow(color: Color(0x3310241D), blurRadius: 18, offset: Offset(0, 8))],
      ),
      child: Stack(children: [
        Positioned(
          right: -30,
          top: -20,
          child: Transform.rotate(
            angle: 0.5,
            child: Container(
              width: 150,
              height: 150,
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(34),
                gradient: const LinearGradient(colors: [Color(0x26FFFFFF), Color(0x05FFFFFF)]),
              ),
            ),
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 18, 20, 20),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            EyebrowLabel(['Outstanding', if (aptCode != null) aptCode!].join(' · '), color: AppColors.warning),
            const SizedBox(height: 8),
            AmountText(outstanding, fontSize: 40, color: Colors.white, currencyScale: 0.5),
            const SizedBox(height: 14),
            Row(children: [
              if (onPayAll != null) ...[
                PressScale(
                  child: FilledButton(
                    onPressed: onPayAll,
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.white,
                      foregroundColor: AppColors.ink,
                      minimumSize: const Size(0, 42),
                      padding: const EdgeInsets.symmetric(horizontal: 18),
                    ),
                    child: const Text('Pay all due'),
                  ),
                ),
                const SizedBox(width: 10),
              ],
              TextButton(
                onPressed: onLedger,
                style: TextButton.styleFrom(foregroundColor: AppColors.warning),
                child: const Text('Ledger →'),
              ),
            ]),
          ]),
        ),
      ]),
    );
  }
}

/// RES-02: the bills as a table that scrolls sideways: month, bill, late fee, total, due, status.
class _BillTable extends StatelessWidget {
  const _BillTable({required this.bills, required this.payments});
  final List<Bill> bills;
  final List<Payment> payments;

  static const _w = [86.0, 78.0, 70.0, 84.0, 74.0, 112.0];

  @override
  Widget build(BuildContext context) {
    Widget head(String t, int i, {bool end = false}) => SizedBox(
          width: _w[i],
          child: Text(t.toUpperCase(),
              textAlign: end ? TextAlign.right : TextAlign.left, style: kMonoLabel.copyWith(fontSize: 10)),
        );
    return DecoratedBox(
      decoration: cardDecoration(),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(AppRadii.card),
        child: SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 14),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Row(children: [
                head('Month', 0),
                head('Bill', 1, end: true),
                head('Late fee', 2, end: true),
                head('Total', 3, end: true),
                head('Due', 4, end: true),
                head('Status', 5, end: true),
              ]),
            ),
            for (final b in bills) ...[
              SizedBox(width: _w.reduce((a, c) => a + c), child: const Divider(height: 1)),
              _BillRow(b, b.isPayable ? billSubmission(b.id, payments) : null, widths: _w),
            ],
          ]),
        ),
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
  const _BillRow(this.bill, this.submission, {required this.widths});
  final Bill bill;
  final BillSubmission? submission;
  final List<double> widths;

  @override
  Widget build(BuildContext context) {
    final due = bill.dueDate == null ? null : DateTime.tryParse(bill.dueDate!);
    final overdue = duesFilterMatches(bill, DuesFilter.overdue, DateTime.now());
    final amountColor = overdue ? AppColors.danger : AppColors.text;
    Widget cell(int i, Widget child) => SizedBox(width: widths[i], child: Align(alignment: Alignment.centerRight, child: child));
    return InkWell(
      onTap: () => context.go('/resident/dues/bill/${bill.id}'),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 13),
        child: Row(children: [
          SizedBox(
            width: widths[0],
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(shortMonthLabel(bill.billingMonth), style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13.5)),
              if (submission != null)
                Text(submission!.label,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        fontSize: 11, color: submission!.isWaiting ? const Color(0xFFB0700E) : AppColors.danger)),
            ]),
          ),
          cell(1, AmountText(bill.baseAmountPaise, fontSize: 13, fontWeight: FontWeight.w500, animate: false)),
          cell(
              2,
              bill.lateFeePaise > 0
                  ? AmountText(bill.lateFeePaise, fontSize: 13, fontWeight: FontWeight.w500, color: AppColors.danger, animate: false)
                  : const Text('–', style: TextStyle(color: AppColors.textMuted))),
          cell(3, AmountText(bill.totalPaise, fontSize: 13.5, color: amountColor, animate: false)),
          cell(
              4,
              Text(due == null ? '-' : DateFormat('d MMM').format(due),
                  style: TextStyle(fontSize: 12.5, color: overdue ? AppColors.danger : AppColors.textMuted))),
          cell(5, StatusChip(bill.status)),
        ]),
      ),
    );
  }
}

/// "Jul 2026" for a billing month.
String shortMonthLabel(String isoDate) {
  final d = DateTime.tryParse(isoDate);
  return d == null ? isoDate : DateFormat('MMM y').format(d);
}
