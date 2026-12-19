import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/filter_chips.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../account/profile_repository.dart';
import 'dues_repository.dart';

/// The kinds of entry the chips above the ledger table pick out.
enum LedgerFilter { all, bills, payments, lateFees }

bool isLateFeeEntry(LedgerEntry e) => e.debitPaise > 0 && e.description.toLowerCase().startsWith('late fee');

bool ledgerFilterMatches(LedgerEntry e, LedgerFilter f) => switch (f) {
      LedgerFilter.all => true,
      LedgerFilter.payments => e.creditPaise > 0,
      LedgerFilter.lateFees => isLateFeeEntry(e),
      LedgerFilter.bills => e.debitPaise > 0 && !isLateFeeEntry(e),
    };

/// DS3 (RES-04): the flat's account, with charges (debit), payments (credit) and the running
/// balance, plus the statement as a PDF.
class LedgerScreen extends ConsumerStatefulWidget {
  const LedgerScreen({super.key});

  @override
  ConsumerState<LedgerScreen> createState() => _LedgerScreenState();
}

class _LedgerScreenState extends ConsumerState<LedgerScreen> {
  LedgerFilter _filter = LedgerFilter.all;
  int? _year;

  @override
  Widget build(BuildContext context) {
    final profile = ref.watch(profileProvider).valueOrNull;
    return Scaffold(
      body: AsyncBody<List<LedgerEntry>>(
        value: ref.watch(ledgerProvider),
        onRetry: () => ref.invalidate(ledgerProvider),
        data: (entries) {
          final years = {for (final e in entries) if (DateTime.tryParse(e.date) case final d?) d.year}.toList()
            ..sort((a, b) => b.compareTo(a));
          final year = _year ?? (years.isEmpty ? null : years.first);
          final shown = [
            for (final e in entries)
              if ((year == null || DateTime.tryParse(e.date)?.year == year) && ledgerFilterMatches(e, _filter)) e
          ];
          final closing = entries.isEmpty ? 0 : entries.last.runningBalancePaise;
          return RefreshIndicator(
            onRefresh: () => ref.refresh(ledgerProvider.future),
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
              children: staggered([
                const PageHeader(
                    eyebrow: 'Ledger · Resident', title: 'My ledger', subtitle: "Your flat's double-entry ledger. Read-only."),
                const AdStrip(placement: AdPlacement.top, screen: 'LEDGER'),
                const SizedBox(height: 8),
                _ClosingBalance(balancePaise: closing),
                if (profile?.aptCode != null)
                  Padding(
                    padding: const EdgeInsets.only(top: 14, bottom: 10),
                    child: Text(
                        ['Ledger for ${profile!.aptCode}', if (profile.flatLabel != null) 'Flat ${profile.flatLabel!.split(' · ').first}']
                            .join(' · '),
                        style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
                  )
                else
                  const SizedBox(height: 14),
                if (years.isNotEmpty)
                  Align(
                    alignment: Alignment.centerLeft,
                    child: _YearPicker(years: years, year: year, onChanged: (y) => setState(() => _year = y)),
                  ),
                const SizedBox(height: 12),
                FilterChips<LedgerFilter>(
                  options: const [
                    (LedgerFilter.all, 'All'),
                    (LedgerFilter.bills, 'Bills'),
                    (LedgerFilter.payments, 'Payments'),
                    (LedgerFilter.lateFees, 'Late fees'),
                  ],
                  selected: _filter,
                  onSelected: (f) => setState(() => _filter = f),
                ),
                const SizedBox(height: 12),
                if (entries.isEmpty)
                  const Padding(padding: EdgeInsets.only(top: 60), child: Center(child: Text('No entries yet.')))
                else if (shown.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(top: 40),
                    child: Center(child: Text('No entries match this filter.', style: TextStyle(color: AppColors.textMuted))),
                  )
                else
                  _LedgerTable(entries: shown),
                const SizedBox(height: 14),
                const LedgerPdfButton(),
                const Padding(
                  padding: EdgeInsets.fromLTRB(4, 10, 4, 0),
                  child: Text('Entries are final. A correction is posted as a reversal entry.',
                      style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
                ),
                const SizedBox(height: 12),
                const AdStrip(placement: AdPlacement.bottom, screen: 'LEDGER'),
              ]),
            ),
          );
        },
      ),
    );
  }
}

/// RES-04: "Closing balance · you owe ₹5,200" in pale red, or the credit in pale green.
class _ClosingBalance extends StatelessWidget {
  const _ClosingBalance({required this.balancePaise});
  final int balancePaise;

  @override
  Widget build(BuildContext context) {
    final owes = balancePaise > 0;
    final color = owes ? AppColors.danger : AppColors.action;
    return Container(
      padding: const EdgeInsets.fromLTRB(18, 16, 18, 18),
      decoration: BoxDecoration(
        color: owes ? const Color(0xFFFBE3DF) : AppColors.actionSoft,
        borderRadius: BorderRadius.circular(AppRadii.card),
        border: Border.all(color: color.withValues(alpha: 0.18)),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(owes ? 'Closing balance · you owe' : (balancePaise < 0 ? 'Closing balance · in credit' : 'Closing balance'),
                style: TextStyle(fontSize: 12.5, color: color.withValues(alpha: 0.85), fontWeight: FontWeight.w500)),
            const SizedBox(height: 6),
            AmountText(balancePaise.abs(), fontSize: 30, color: color, currencyScale: 0.55),
          ]),
        ),
        StatusPill(owes ? 'Debit' : 'Credit', tone: owes ? PillTone.red : PillTone.green),
      ]),
    );
  }
}

class _YearPicker extends StatelessWidget {
  const _YearPicker({required this.years, required this.year, required this.onChanged});
  final List<int> years;
  final int? year;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        decoration: BoxDecoration(
          color: AppColors.surface,
          borderRadius: BorderRadius.circular(AppRadii.input),
          border: Border.all(color: AppColors.border),
        ),
        child: DropdownButtonHideUnderline(
          child: DropdownButton<int>(
            value: year,
            icon: const Icon(LucideIcons.chevronDown, size: 16),
            borderRadius: BorderRadius.circular(AppRadii.input),
            style: const TextStyle(fontFamily: AppFonts.sans, fontSize: 14, color: AppColors.text, fontWeight: FontWeight.w600),
            items: [for (final y in years) DropdownMenuItem(value: y, child: Text('$y'))],
            onChanged: (y) => y == null ? null : onChanged(y),
          ),
        ),
      );
}

/// RES-04: date, particulars, debit, credit and balance in a table that scrolls sideways,
/// with the totals of the rows shown at the bottom.
class _LedgerTable extends StatelessWidget {
  const _LedgerTable({required this.entries});
  final List<LedgerEntry> entries;

  static const _w = [58.0, 168.0, 84.0, 84.0, 92.0];

  @override
  Widget build(BuildContext context) {
    final debit = entries.fold<int>(0, (a, e) => a + e.debitPaise);
    final credit = entries.fold<int>(0, (a, e) => a + e.creditPaise);
    Widget head(String t, int i, {bool end = false}) => SizedBox(
          width: _w[i],
          child: Text(t.toUpperCase(),
              textAlign: end ? TextAlign.right : TextAlign.left, style: kMonoLabel.copyWith(fontSize: 10)),
        );
    Widget money(int i, int paise, {bool bold = false, Color? color}) => SizedBox(
          width: _w[i],
          child: Align(
            alignment: Alignment.centerRight,
            child: paise == 0
                ? const Text('–', style: TextStyle(color: AppColors.textMuted))
                : Text(formatPaise(paise).replaceAll('₹', '').replaceAll(RegExp(r'\.00$'), ''),
                    style: TextStyle(
                        fontFamily: AppFonts.mono,
                        fontSize: 12.5,
                        fontWeight: bold ? FontWeight.w700 : FontWeight.w500,
                        color: color ?? AppColors.text)),
          ),
        );
    final width = _w.reduce((a, b) => a + b);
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
                head('Date', 0),
                head('Particulars', 1),
                head('Debit (₹)', 2, end: true),
                head('Credit (₹)', 3, end: true),
                head('Balance', 4, end: true),
              ]),
            ),
            for (final e in entries) ...[
              SizedBox(width: width, child: const Divider(height: 1)),
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 11),
                child: Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
                  SizedBox(
                    width: _w[0],
                    child: Text(shortDayLabel(e.date), style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
                  ),
                  SizedBox(
                    width: _w[1],
                    child: Padding(
                      padding: const EdgeInsets.only(right: 8),
                      child: Text(e.description.isEmpty ? (e.creditPaise > 0 ? 'Payment' : 'Charge') : e.description,
                          style: const TextStyle(fontSize: 12.5, color: AppColors.text, height: 1.3)),
                    ),
                  ),
                  money(2, e.debitPaise),
                  money(3, e.creditPaise, color: AppColors.action),
                  money(4, e.runningBalancePaise, color: AppColors.textMuted),
                ]),
              ),
            ],
            SizedBox(width: width, child: const Divider(height: 1)),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Row(children: [
                SizedBox(
                  width: _w[0] + _w[1],
                  child: const Text('Totals', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
                ),
                money(2, debit, bold: true),
                money(3, credit, bold: true, color: AppColors.action),
                SizedBox(width: _w[4]),
              ]),
            ),
          ]),
        ),
      ),
    );
  }
}

/// "1 Jul" for an ISO date.
String shortDayLabel(String iso) {
  final d = DateTime.tryParse(iso);
  return d == null ? iso : DateFormat('d MMM').format(d);
}

/// Downloads the statement and opens it. One download at a time; errors show as a message.
class LedgerPdfButton extends ConsumerStatefulWidget {
  const LedgerPdfButton({super.key});

  @override
  ConsumerState<LedgerPdfButton> createState() => _LedgerPdfButtonState();
}

class _LedgerPdfButtonState extends ConsumerState<LedgerPdfButton> {
  bool _busy = false;

  Future<void> _download() async {
    if (_busy) return;
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final bytes = await ref.read(duesRepositoryProvider).ledgerPdf();
      await saveAndOpenPdf(bytes, 'ledger-statement.pdf');
    } on ApiError catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return OutlinedButton.icon(
      onPressed: _busy ? null : _download,
      icon: _busy
          ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
          : const Icon(LucideIcons.download, size: 18),
      label: const Text('Download ledger PDF'),
    );
  }
}
