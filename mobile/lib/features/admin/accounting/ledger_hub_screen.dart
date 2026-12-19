import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../../shared/segmented_tabs.dart';
import '../../auth/session_provider.dart';
import '../../resident/dues/ledger_screen.dart' show shortDayLabel;
import 'accounting_repository.dart';
import 'advances_screen.dart';
import 'export_file.dart';
import 'journal_screen.dart';
import 'reports_screens.dart';

enum _LedgerView { journal, trial, reports }

/// DS4 (ADM-07): the books. Manual journal entries, the trial balance, and the reports.
/// The full society ledger is downloaded as Excel: the server has no list of every posting.
class LedgerHubScreen extends ConsumerStatefulWidget {
  const LedgerHubScreen({super.key});

  @override
  ConsumerState<LedgerHubScreen> createState() => _LedgerHubScreenState();
}

class _LedgerHubScreenState extends ConsumerState<LedgerHubScreen> {
  _LedgerView _view = _LedgerView.journal;
  String _filter = '';

  void _open(Widget screen) => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => screen));

  @override
  Widget build(BuildContext context) {
    // The server lets SUPER_ADMIN, ADMIN and ACCOUNTANT read advances; AUDITOR is refused.
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    final Widget content = switch (_view) {
      _LedgerView.journal => _journal(canWrite),
      _LedgerView.trial => _trial(),
      _LedgerView.reports => _reports(canWrite),
    };
    return Scaffold(
      body: RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(journalsProvider);
          ref.invalidate(trialBalanceProvider);
        },
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: staggered([
            const PageHeader(
              eyebrow: 'Accounts · Admin',
              title: 'Ledger & journal',
              subtitle: 'Society double-entry ledger, manual journals and trial balance.',
            ),
            const AdStrip(placement: AdPlacement.top, screen: 'LEDGER'),
            const SizedBox(height: 12),
            SegmentedTabs<_LedgerView>(
              segments: const [
                (_LedgerView.journal, 'Journal entries'),
                (_LedgerView.trial, 'Trial balance'),
                (_LedgerView.reports, 'Reports'),
              ],
              selected: _view,
              onChanged: (v) => setState(() => _view = v),
            ),
            const SizedBox(height: 12),
            AnimatedSwitcher(
              duration: Motion.enabled(context) ? const Duration(milliseconds: 220) : Duration.zero,
              child: KeyedSubtree(key: ValueKey(_view), child: content),
            ),
            const SizedBox(height: 14),
            OutlinedButton.icon(
              style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(50), backgroundColor: Colors.white),
              onPressed: () => exportFile(context, ref, '/ledger/export', 'ledger.xlsx'),
              icon: const Icon(LucideIcons.download, size: 18),
              label: const Text('Export full ledger (XLSX)'),
            ),
            const SizedBox(height: 10),
            const Text('Entries are append-only. Corrections are reversal entries.',
                style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
            const SizedBox(height: 12),
            const AdStrip(placement: AdPlacement.bottom, screen: 'LEDGER'),
          ]),
        ),
      ),
    );
  }

  Widget _journal(bool canWrite) {
    return AsyncBodyInline<List<Journal>>(
      value: ref.watch(journalsProvider),
      onRetry: () => ref.invalidate(journalsProvider),
      data: (all) {
        final q = _filter.toLowerCase();
        final list = [
          for (final j in all)
            if (q.isEmpty ||
                j.description.toLowerCase().contains(q) ||
                journalAccountLabel(j.debitAccount).toLowerCase().contains(q) ||
                journalAccountLabel(j.creditAccount).toLowerCase().contains(q))
              j,
        ];
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          TextField(
            decoration: const InputDecoration(prefixIcon: Icon(LucideIcons.search, size: 18), hintText: 'Filter entries'),
            onChanged: (v) => setState(() => _filter = v.trim()),
          ),
          const SizedBox(height: 12),
          if (list.isEmpty)
            const AppCard(child: Text('No journal entries yet.', style: TextStyle(color: AppColors.textMuted)))
          else
            AppCard(
              padding: EdgeInsets.zero,
              child: SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  _row(const ['DATE', 'DEBIT', 'CREDIT', 'PARTICULARS', 'AMOUNT'], header: true),
                  for (final j in list)
                    _row([
                      shortDayLabel(j.entryDate),
                      journalAccountLabel(j.debitAccount),
                      journalAccountLabel(j.creditAccount),
                      j.description,
                    ], amount: j.amountPaise),
                ]),
              ),
            ),
          if (canWrite) ...[
            const SizedBox(height: 12),
            PressScale(
              child: FilledButton.icon(
                style: FilledButton.styleFrom(backgroundColor: AppColors.ink, minimumSize: const Size.fromHeight(50)),
                onPressed: () => _open(const JournalFormScreen()),
                icon: const Icon(LucideIcons.plus, size: 18),
                label: const Text('New journal entry'),
              ),
            ),
          ],
        ]);
      },
    );
  }

  static const _widths = [70.0, 120.0, 120.0, 170.0, 96.0];

  Widget _row(List<String> cells, {bool header = false, int? amount}) {
    final style = header
        ? const TextStyle(fontFamily: AppFonts.mono, fontSize: 10.5, letterSpacing: 0.6, color: AppColors.textMuted)
        : const TextStyle(fontSize: 13, color: AppColors.text);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
      decoration: const BoxDecoration(border: Border(bottom: BorderSide(color: Color(0xFFEDF1EE)))),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        for (var i = 0; i < cells.length; i++)
          SizedBox(width: _widths[i], child: Text(cells[i], style: style, maxLines: 2, overflow: TextOverflow.ellipsis)),
        SizedBox(
          width: _widths[4],
          child: Align(
            alignment: Alignment.centerRight,
            child: amount == null
                ? (header ? Text('AMOUNT', style: style) : const SizedBox())
                : AmountText(amount, fontSize: 13, fontWeight: FontWeight.w600, animate: false),
          ),
        ),
      ]),
    );
  }

  Widget _trial() {
    return AsyncBodyInline<TrialBalance>(
      value: ref.watch(trialBalanceProvider),
      onRetry: () => ref.invalidate(trialBalanceProvider),
      data: (t) => AppCard(
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Row(children: [
            const Expanded(
              child: Text('Account balances',
                  style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
            ),
            StatusPill(t.balanced ? 'Balanced' : 'Not balanced', tone: t.balanced ? PillTone.green : PillTone.red),
          ]),
          const SizedBox(height: 8),
          for (final e in t.balances.entries)
            Container(
              padding: const EdgeInsets.symmetric(vertical: 10),
              decoration: const BoxDecoration(border: Border(top: BorderSide(color: Color(0xFFEDF1EE)))),
              child: Row(children: [
                Expanded(child: Text(accountLabel(e.key), style: const TextStyle(fontSize: 13.5))),
                AmountText(e.value, fontSize: 13.5, fontWeight: FontWeight.w600),
              ]),
            ),
          const Divider(height: 18),
          Row(children: [
            const Expanded(child: Text('Total debits', style: TextStyle(fontWeight: FontWeight.w700))),
            AmountText(t.totalDebits, fontSize: 14),
          ]),
          const SizedBox(height: 6),
          Row(children: [
            const Expanded(child: Text('Total credits', style: TextStyle(fontWeight: FontWeight.w700))),
            AmountText(t.totalCredits, fontSize: 14),
          ]),
        ]),
      ),
    );
  }

  Widget _reports(bool canSeeAdvances) => Column(children: [
        NavCard(
            icon: LucideIcons.trendingUp,
            title: 'Profit and loss',
            subtitle: 'Income and spending for a period',
            onTap: () => _open(const ProfitLossScreen())),
        NavCard(
            icon: LucideIcons.landmark,
            title: 'Balance sheet',
            subtitle: 'Assets against liabilities',
            onTap: () => _open(const BalanceSheetScreen())),
        NavCard(
            icon: LucideIcons.triangleAlert,
            title: 'Defaulters',
            subtitle: 'Flats with unpaid bills',
            onTap: () => _open(const DefaultersScreen())),
        NavCard(
            icon: LucideIcons.banknote,
            title: 'Collections',
            subtitle: 'Paid per flat',
            onTap: () => _open(const CollectionsScreen())),
        if (canSeeAdvances)
          NavCard(
              icon: LucideIcons.piggyBank,
              title: 'Resident advances',
              subtitle: 'Credit held for flats, and refunds',
              onTap: () => _open(const AdvancesScreen())),
      ]);
}
