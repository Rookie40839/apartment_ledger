import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../resident/dues/dues_repository.dart';
import '../../resident/dues/dues_screen.dart' show billSubtitle, dateTimeLabel, DuesFilter, StatusChip, dateLabel, duesFilterMatches, monthLabel;
import '../../resident/dues/utr_payment.dart' show maxPaymentNote;
import '../admin_dashboard_repository.dart';
import 'billing_repository.dart';
import 'generate_bills_screen.dart';
import 'payment_review.dart';
import 'record_payment_screen.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/dark_pill_fab.dart';
import '../../../shared/filter_chips.dart';
import '../../../shared/chrome.dart';

void _refreshAll(WidgetRef ref) {
  ref.invalidate(adminBillsProvider);
  ref.invalidate(writeOffsProvider);
  ref.invalidate(adminPaymentsProvider);
  ref.invalidate(flaggedPaymentsProvider);
  ref.invalidate(submittedPaymentsProvider);
  ref.invalidate(adminDashboardProvider); // its counts of payments to confirm and review
}

class BillingScreen extends ConsumerWidget {
  const BillingScreen({super.key, this.showPayments = false});

  /// Start on the Payments tab.
  final bool showPayments;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    return DefaultTabController(
      key: ValueKey(showPayments), // a link to the other tab also works once this screen is open
      length: 2,
      initialIndex: showPayments ? 1 : 0,
      child: Scaffold(
        // DS4 (ADM-04): the shell's top bar carries the title; this bar holds only the tabs.
        appBar: SubPageAppBar(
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
        subtitle: Text(billSubtitle(bill)),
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
  const _PaymentsTab({required this.canWrite});
  final bool canWrite;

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
            padding: const EdgeInsets.all(16),
            children: [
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
