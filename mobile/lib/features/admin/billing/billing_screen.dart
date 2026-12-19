import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../resident/dues/dues_repository.dart';
import '../../resident/dues/dues_screen.dart' show dateTimeLabel, shortMonthLabel, DuesFilter, StatusChip, dateLabel, duesFilterMatches, monthLabel;
import '../../resident/dues/utr_payment.dart' show maxPaymentNote;
import '../admin_dashboard_repository.dart';
import 'billing_repository.dart';
import 'generate_bills_screen.dart';
import 'payment_review.dart';
import 'record_payment_screen.dart';
import '../../../shared/amount_text.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../../shared/segmented_tabs.dart';
import '../../../shared/stat_tile.dart';
import '../../../shared/filter_chips.dart';

void _refreshAll(WidgetRef ref) {
  ref.invalidate(adminBillsProvider);
  ref.invalidate(writeOffsProvider);
  ref.invalidate(adminPaymentsProvider);
  ref.invalidate(flaggedPaymentsProvider);
  ref.invalidate(submittedPaymentsProvider);
  ref.invalidate(adminDashboardProvider); // its counts of payments to confirm and review
}

class BillingScreen extends ConsumerStatefulWidget {
  const BillingScreen({super.key, this.showPayments = false});

  /// Start on the Payments tab.
  final bool showPayments;

  @override
  ConsumerState<BillingScreen> createState() => _BillingScreenState();
}

class _BillingScreenState extends ConsumerState<BillingScreen> {
  late bool _payments = widget.showPayments;

  @override
  void didUpdateWidget(BillingScreen old) {
    super.didUpdateWidget(old);
    // A link to the other tab also works once this screen is open.
    if (old.showPayments != widget.showPayments) _payments = widget.showPayments;
  }

  @override
  Widget build(BuildContext context) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    final waiting = ref.watch(submittedPaymentsProvider).valueOrNull?.length ?? 0;
    final header = <Widget>[
      const PageHeader(
        eyebrow: 'Billing · Admin',
        title: 'Bill management',
        barTitle: 'Bill management',
        subtitle: 'Every bill for the society. Void, record, or add charges.',
      ),
      const AdStrip(placement: AdPlacement.top, screen: 'BILLING'),
      const SizedBox(height: 12),
      SegmentedTabs<bool>(
        segments: [(false, 'Bills'), (true, waiting > 0 ? 'Payments ($waiting)' : 'Payments')],
        selected: _payments,
        onChanged: (v) => setState(() => _payments = v),
      ),
      const SizedBox(height: 12),
    ];
    return Scaffold(
      body: AnimatedSwitcher(
        duration: Motion.enabled(context) ? const Duration(milliseconds: 220) : Duration.zero,
        child: _payments
            ? _PaymentsTab(key: const ValueKey('payments'), canWrite: canWrite, header: header)
            : _BillsTab(key: const ValueKey('bills'), canWrite: canWrite, header: header),
      ),
    );
  }
}

const _filters = [('ALL', 'All'), ('PAID', 'Paid'), ('DUE', 'Pending'), ('OVERDUE', 'Overdue'), ('VOID', 'Void')];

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
  const _BillsTab({super.key, required this.canWrite, required this.header});
  final bool canWrite;
  final List<Widget> header;
  @override
  ConsumerState<_BillsTab> createState() => _BillsTabState();
}

class _BillsTabState extends ConsumerState<_BillsTab> {
  String _filter = 'ALL';
  String _search = '';
  String? _month; // yyyy-MM-01, or null for every month

  bool _isVoid(Bill b) => b.status == 'VOID' || b.status == 'CANCELLED';

  @override
  Widget build(BuildContext context) {
    return AsyncBody<List<Bill>>(
      value: ref.watch(adminBillsProvider),
      onRetry: () => ref.invalidate(adminBillsProvider),
      data: (all) {
        final today = DateTime.now();
        final months = {for (final b in all) b.billingMonth}.toList()..sort((a, b) => b.compareTo(a));
        final inMonth = [for (final b in all) if (_month == null || b.billingMonth == _month) b];
        final live = [for (final b in inMonth) if (!_isVoid(b)) b];
        final billed = live.fold<int>(0, (t, b) => t + b.totalPaise);
        final collected = live.fold<int>(0, (t, b) => t + b.amountPaidPaise);
        final pending = live.where((b) => b.isPayable).fold<int>(0, (t, b) => t + b.outstandingPaise);
        final overdue = live
            .where((b) => duesFilterMatches(b, DuesFilter.overdue, today))
            .fold<int>(0, (t, b) => t + b.outstandingPaise);
        final list = [
          for (final b in inMonth)
            if (adminBillMatches(b, _filter, today) &&
                (_search.isEmpty || (b.aptCode ?? '').toLowerCase().contains(_search)))
              b,
        ];
        Widget tile(String label, int paise, [Color? color]) => StatTile(
              label: label,
              value: AmountText(paise, fontSize: 22, color: color, compact: true, currencyScale: 0.85),
            );
        Widget pair(Widget a, Widget b) => Padding(
              padding: const EdgeInsets.only(bottom: 10),
              child: IntrinsicHeight(
                child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  Expanded(child: a),
                  const SizedBox(width: 10),
                  Expanded(child: b),
                ]),
              ),
            );
        return RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(adminBillsProvider);
            await ref.read(adminBillsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: staggered([
              ...widget.header,
              pair(tile('Total billed', billed), tile('Collected', collected, AppColors.action)),
              pair(tile('Pending', pending, const Color(0xFFB0700E)), tile('Overdue', overdue, AppColors.danger)),
              Row(children: [
                Expanded(
                  child: TextField(
                    decoration: const InputDecoration(
                        prefixIcon: Icon(LucideIcons.search, size: 18), hintText: 'Search apt code'),
                    onChanged: (v) => setState(() => _search = v.trim().toLowerCase()),
                  ),
                ),
                const SizedBox(width: 10),
                SizedBox(
                  width: 130,
                  child: DropdownButtonFormField<String?>(
                    initialValue: _month,
                    isExpanded: true,
                    items: [
                      const DropdownMenuItem(value: null, child: Text('All months')),
                      for (final m in months) DropdownMenuItem(value: m, child: Text(shortMonthLabel(m))),
                    ],
                    onChanged: (v) => setState(() => _month = v),
                  ),
                ),
              ]),
              const SizedBox(height: 12),
              FilterChips<String>(
                options: _filters,
                selected: _filter,
                onSelected: (v) => setState(() => _filter = v),
              ),
              const SizedBox(height: 12),
              if (list.isEmpty)
                const AppCard(child: Text('No bills match.', style: TextStyle(color: AppColors.textMuted)))
              else
                AppCard(
                  padding: EdgeInsets.zero,
                  child: SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      const _BillHeaderRow(),
                      for (final b in list) _BillTile(bill: b, canWrite: widget.canWrite),
                    ]),
                  ),
                ),
              const SizedBox(height: 14),
              if (widget.canWrite)
                PressScale(
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(
                        backgroundColor: AppColors.ink, minimumSize: const Size.fromHeight(50)),
                    onPressed: () => Navigator.of(context)
                        .push(MaterialPageRoute<void>(builder: (_) => const GenerateBillsScreen())),
                    icon: const Icon(LucideIcons.plus, size: 18),
                    label: const Text('Generate bills'),
                  ),
                ),
              const SizedBox(height: 10),
              const Text('Apartment code is the primary key for every billing action. Tap a bill for its actions.',
                  style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
              const SizedBox(height: 12),
              const AdStrip(placement: AdPlacement.bottom, screen: 'BILLING'),
            ]),
          ),
        );
      },
    );
  }
}

const _colWidths = [104.0, 84.0, 92.0, 92.0, 96.0];

class _BillHeaderRow extends StatelessWidget {
  const _BillHeaderRow();

  @override
  Widget build(BuildContext context) {
    const labels = ['APT CODE', 'PERIOD', 'TOTAL', 'OUTSTANDING', 'STATUS'];
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
      decoration: const BoxDecoration(border: Border(bottom: BorderSide(color: AppColors.border))),
      child: Row(children: [
        for (var i = 0; i < labels.length; i++)
          SizedBox(
            width: _colWidths[i],
            child: Text(labels[i],
                style: const TextStyle(
                    fontFamily: AppFonts.mono, fontSize: 10.5, letterSpacing: 0.6, color: AppColors.textMuted)),
          ),
      ]),
    );
  }
}

class _BillTile extends ConsumerWidget {
  const _BillTile({required this.bill, required this.canWrite});
  final Bill bill;
  final bool canWrite;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final isVoid = bill.status == 'VOID' || bill.status == 'CANCELLED';
    final style = TextStyle(
      fontSize: 13,
      color: isVoid ? AppColors.textMuted : AppColors.text,
      decoration: isVoid ? TextDecoration.lineThrough : null,
    );
    Widget cell(int i, Widget child) => SizedBox(width: _colWidths[i], child: Align(alignment: Alignment.centerLeft, child: child));
    return InkWell(
      onTap: () => _actions(context, ref),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
        decoration: BoxDecoration(
          color: isVoid ? const Color(0xFFF6F8F7) : null,
          border: const Border(bottom: BorderSide(color: Color(0xFFEDF1EE))),
        ),
        child: Semantics(
          label: '${bill.aptCode ?? 'Flat'} · ${monthLabel(bill.billingMonth)}',
          child: Row(children: [
            cell(0, AptCodeTag(bill.aptCode ?? '-', struck: isVoid)),
            cell(1, Text(shortMonthLabel(bill.billingMonth), style: style)),
            cell(2, DefaultTextStyle.merge(style: style, child: AmountText(bill.totalPaise, fontSize: 13, fontWeight: FontWeight.w500, animate: false))),
            cell(3, DefaultTextStyle.merge(style: style, child: AmountText(bill.isPaid ? 0 : bill.outstandingPaise, fontSize: 13, fontWeight: FontWeight.w600, animate: false))),
            cell(4, StatusChip(bill.status)),
          ]),
        ),
      ),
    );
  }

  void _actions(BuildContext context, WidgetRef ref) {
    final canVoid = canWrite && bill.status != 'VOID' && bill.status != 'CANCELLED' && !bill.isPaid && bill.writtenOffPaise == 0;
    final canWriteOff = ref.read(sessionProvider).valueOrNull?.role.canWriteOff ?? false;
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
          if (bill.writtenOffPaise > 0) _WrittenOff(bill),
          if (canWrite && bill.isPayable)
            ListTile(
              leading: const Icon(Icons.payments_outlined),
              title: const Text('Record payment'),
              onTap: () {
                Navigator.pop(ctx);
                Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => RecordPaymentScreen(bill: bill)));
              },
            ),
          if (canWriteOff && bill.isPayable)
            ListTile(
              leading: const Icon(Icons.remove_circle_outline),
              title: const Text('Write off'),
              onTap: () {
                Navigator.pop(ctx);
                _writeOff(context, ref);
              },
            ),
          if (canWriteOff && bill.writtenOffPaise > 0)
            ListTile(
              leading: const Icon(Icons.undo),
              title: const Text('Undo write-off'),
              onTap: () {
                Navigator.pop(ctx);
                _withReason(context, ref, 'Undo the write-off?', 'Undo',
                    (r) => ref.read(billingRepositoryProvider).reverseWriteOff(bill.id, r));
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

  Future<void> _writeOff(BuildContext context, WidgetRef ref) async {
    final due = bill.outstandingPaise;
    final v = await promptFields(
      context,
      title: 'Write off dues',
      labels: ['Amount (₹), up to ${formatPaise(due)}', 'Reason (required)'],
      maxLines: const [1, 3],
      initial: ['${due ~/ 100}.${(due % 100).toString().padLeft(2, '0')}'],
      confirm: 'Write off',
    );
    if (v == null || !context.mounted) return;
    final paise = parseRupeesToPaise(v[0]);
    final error = paise == null || paise <= 0 || paise > due
        ? 'Enter an amount up to ${formatPaise(due)}.'
        : v[1].isEmpty
            ? 'A reason is required.'
            : null;
    if (error != null) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(error)));
      return;
    }
    if (await runWithToast(context, () => ref.read(billingRepositoryProvider).writeOff(bill.id, paise!, v[1]))) {
      _refreshAll(ref);
    }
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

/// W4: what was written off this bill, by whom and why.
class _WrittenOff extends ConsumerWidget {
  const _WrittenOff(this.bill);
  final Bill bill;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final rows = ref.watch(writeOffsProvider).valueOrNull ?? const <BillWriteOff>[];
    return ListTile(
      title: Text('Written off ${formatPaise(bill.writtenOffPaise)}'),
      subtitle: Text([
        for (final w in rows)
          if (w.billId == bill.id && !w.reversed) '${formatPaise(w.amountPaise)} by ${w.by ?? 'unknown'}: ${w.reason}',
      ].join('\n')),
    );
  }
}

class _PaymentsTab extends ConsumerWidget {
  const _PaymentsTab({super.key, required this.canWrite, required this.header});
  final bool canWrite;
  final List<Widget> header;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final flagged = ref.watch(flaggedPaymentsProvider).valueOrNull ?? const <Payment>[];
    final submittedValue = ref.watch(submittedPaymentsProvider);
    final submitted = submittedValue.valueOrNull ?? const <SubmittedPayment>[];
    return AsyncBody<List<Payment>>(
      value: ref.watch(adminPaymentsProvider),
      onRetry: () => ref.invalidate(adminPaymentsProvider),
      data: (all) {
        // Submitted and flagged ones appear once, in their own sections, not again in the list below.
        final list = [for (final p in all) if (p.status != 'FLAGGED' && p.status != 'SUBMITTED') p];
        return RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(flaggedPaymentsProvider);
            ref.invalidate(submittedPaymentsProvider);
            ref.invalidate(adminPaymentsProvider);
            await ref.read(adminPaymentsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              ...header,
              // Said out loud: these rows are left out of the list below, so a failure must not hide them.
              if (submittedValue.hasError)
                Card(
                  child: ListTile(
                    title: const Text('Could not load the payments to confirm.'),
                    trailing: TextButton(
                      onPressed: () => ref.invalidate(submittedPaymentsProvider),
                      child: const Text('Try again'),
                    ),
                  ),
                ),
              if (submitted.isNotEmpty) ...[
                Text('To confirm (${submitted.length})', style: Theme.of(context).textTheme.titleMedium),
                const Padding(
                  padding: EdgeInsets.only(top: 4, bottom: 8),
                  child: Text('Residents paid and entered these UTRs. Find each one in your bank or UPI statement '
                      'before confirming.'),
                ),
                for (final p in submitted) SubmittedPaymentTile(payment: p, canWrite: canWrite),
                const Divider(height: 32),
              ],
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

/// V3: "Entered by Asha Rao (Accountant), 5 Dec 2026, 3:00 PM". Says so when nobody was stored.
String actorLine(String step, PaymentActor? by) {
  if (by == null) return '$step by: not recorded';
  final role = by.role?.replaceAll('_', ' ').toLowerCase();
  return '$step by ${by.name}'
      '${role == null || role.isEmpty ? '' : ' (${role[0].toUpperCase()}${role.substring(1)})'}'
      '${by.at == null ? '' : ', ${dateTimeLabel(by.at!)}'}';
}

/// A payment a resident submitted with a UTR. Long-press the UTR to copy it.
class SubmittedPaymentTile extends StatelessWidget {
  const SubmittedPaymentTile({super.key, required this.payment, required this.canWrite});
  final SubmittedPayment payment;
  final bool canWrite;

  @override
  Widget build(BuildContext context) {
    final p = payment;
    final utr = p.utr;
    return _ReviewTile(
      paymentId: p.id,
      aptCode: p.aptCode,
      amountPaise: p.amountPaise,
      status: 'SUBMITTED',
      billCount: p.bills.length,
      canWrite: canWrite,
      details: [
        Text([
          if (p.residentName != null) p.residentName!,
          if (p.bills.length == 1) '${monthLabel(p.bills.first.billingMonth)} bill',
          if (p.bills.length > 1) '${p.bills.length} bills',
        ].join(' · ')),
        if (p.bills.length > 1)
          for (final b in p.bills) Text('${monthLabel(b.billingMonth)}: ${formatPaise(b.amountPaise)}'),
        Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod?.replaceAll('_', ' ') ?? '-'}'),
        if (utr != null)
          InkWell(
            onLongPress: () async {
              final messenger = ScaffoldMessenger.of(context);
              await Clipboard.setData(ClipboardData(text: utr));
              messenger.showSnackBar(const SnackBar(content: Text('UTR copied.')));
            },
            child: Padding(padding: const EdgeInsets.symmetric(vertical: 4), child: Text('UTR $utr')),
          ),
        if (p.notes != null && p.notes!.isNotEmpty) Text('Note: ${p.notes}'),
        Text(actorLine('Entered', p.enteredBy)),
      ],
    );
  }
}

/// A recorded payment the server held back as a possible duplicate.
class FlaggedPaymentTile extends StatelessWidget {
  const FlaggedPaymentTile({super.key, required this.payment, required this.canWrite});
  final Payment payment;
  final bool canWrite;

  @override
  Widget build(BuildContext context) {
    final p = payment;
    return _ReviewTile(
      paymentId: p.id,
      aptCode: p.aptCode,
      amountPaise: p.amountPaise,
      status: 'FLAGGED',
      canWrite: canWrite,
      details: [
        Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod ?? '-'}'
            '${p.referenceId != null ? ' · Ref ${p.referenceId}' : ''}'),
        Text(actorLine('Entered', p.enteredBy)),
      ],
    );
  }
}

/// One payment waiting for the committee, with Confirm and Reject for roles that can write.
class _ReviewTile extends ConsumerWidget {
  const _ReviewTile({
    required this.paymentId,
    required this.aptCode,
    required this.amountPaise,
    required this.status,
    required this.details,
    required this.canWrite,
    this.billCount = 1,
  });

  final String paymentId;
  final String? aptCode;
  final int amountPaise;
  final String status;
  final List<Widget> details;
  final bool canWrite;
  final int billCount;

  /// Reloads after a failure too: on a 409 someone else already handled this payment.
  Future<void> _run(BuildContext context, WidgetRef ref, Future<void> Function(BillingRepository) action) async {
    final repo = ref.read(billingRepositoryProvider);
    await runWithToast(context, () => action(repo));
    if (context.mounted) _refreshAll(ref);
  }

  Future<void> _confirm(BuildContext context, WidgetRef ref) async {
    ConfirmPreview? preview;
    if (!await runWithToast(context, () async => preview = await ref.read(billingRepositoryProvider).confirmPreview(paymentId)) ||
        !context.mounted) {
      if (context.mounted) _refreshAll(ref); // someone else may have handled it
      return;
    }
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Confirm this payment?'),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('${formatPaise(amountPaise)} from ${aptCode ?? 'the flat'} will be applied to ${billCount > 1 ? '$billCount bills' : 'the bill'} '
              'and recorded in the books.'),
          ...paymentReviewLines(ctx, preview!, 'Confirming', flat: aptCode),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Confirm')),
        ],
      ),
    );
    if (ok != true || !context.mounted) return;
    await _run(context, ref, (repo) => repo.confirmPayment(paymentId, preview!));
  }

  Future<void> _reject(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context, title: 'Reject this payment?', labels: const ['Why (required)'], confirm: 'Reject');
    if (v == null || !context.mounted) return;
    final problem = v[0].isEmpty
        ? 'A note is required.'
        : v[0].length > maxPaymentNote
            ? 'Keep the note to $maxPaymentNote characters.'
            : null;
    if (problem != null) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(problem)));
      return;
    }
    await _run(context, ref, (repo) => repo.rejectPayment(paymentId, v[0]));
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Card(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 8, 4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('${aptCode ?? 'Flat'} · ${formatPaise(amountPaise)}', style: Theme.of(context).textTheme.titleMedium),
          ...details,
          if (canWrite)
            Row(mainAxisAlignment: MainAxisAlignment.end, children: [
              TextButton(onPressed: () => _reject(context, ref), child: const Text('Reject')),
              const SizedBox(width: 8),
              FilledButton.tonal(onPressed: () => _confirm(context, ref), child: const Text('Confirm')),
            ])
          else
            Padding(padding: const EdgeInsets.only(bottom: 8), child: StatusChip(status)),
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
        subtitle: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('${dateLabel(p.paymentDate)} · ${p.paymentMethod ?? '-'}'),
          Text(actorLine('Entered', p.enteredBy)),
          if (p.status == 'CONFIRMED') Text(actorLine('Confirmed', p.confirmedBy)),
          if (p.isRejected) Text(actorLine('Rejected', p.rejectedBy)),
        ]),
        trailing: p.hasReceipt
            ? TextButton(onPressed: _busy ? null : _receipt, child: Text(_busy ? '…' : 'Receipt'))
            : StatusChip(p.status),
      ),
    );
  }
}
