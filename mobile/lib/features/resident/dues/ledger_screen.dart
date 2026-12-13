import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/page_header.dart';
import 'dues_repository.dart';
import 'dues_screen.dart';

/// DS3 (RES-04): the flat's account, with charges (debit), payments (credit) and the running
/// balance, plus the statement as a PDF.
class LedgerScreen extends ConsumerWidget {
  const LedgerScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      body: AsyncBody<List<LedgerEntry>>(
        value: ref.watch(ledgerProvider),
        onRetry: () => ref.invalidate(ledgerProvider),
        data: (entries) => RefreshIndicator(
          onRefresh: () => ref.refresh(ledgerProvider.future),
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              const AdStrip(placement: AdPlacement.top, screen: 'LEDGER'),
              const SizedBox(height: 6),
              const PageHeader(title: 'My ledger', subtitle: 'Every charge and payment for your flat, with the balance.'),
              const LedgerPdfButton(),
              const SizedBox(height: 12),
              if (entries.isEmpty)
                const Padding(padding: EdgeInsets.only(top: 80), child: Center(child: Text('No entries yet.')))
              else
                Card(
                  child: Column(children: [
                    for (var i = 0; i < entries.length; i++) ...[
                      if (i > 0) const Divider(height: 1),
                      _EntryRow(entries[i]),
                    ],
                  ]),
                ),
            ],
          ),
        ),
      ),
    );
  }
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
          : const Icon(Icons.picture_as_pdf_outlined),
      label: const Text('Download ledger PDF'),
    );
  }
}

class _EntryRow extends StatelessWidget {
  const _EntryRow(this.e);
  final LedgerEntry e;

  @override
  Widget build(BuildContext context) {
    final isCredit = e.creditPaise > 0;
    final amount = isCredit ? e.creditPaise : e.debitPaise;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      child: Row(children: [
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(e.description.isEmpty ? (isCredit ? 'Payment' : 'Charge') : e.description,
                style: const TextStyle(fontWeight: FontWeight.w600)),
            const SizedBox(height: 2),
            Row(children: [
              Text('${dateLabel(e.date)} · Balance ', style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
              AmountText(e.runningBalancePaise, fontSize: 12, color: AppColors.textMuted, alwaysShowPaise: true),
            ]),
          ]),
        ),
        Text(isCredit ? '+' : '-',
            style: TextStyle(fontWeight: FontWeight.w600, color: isCredit ? AppColors.action : AppColors.text)),
        AmountText(amount,
            fontSize: 15,
            fontWeight: FontWeight.w600,
            color: isCredit ? AppColors.action : AppColors.text,
            alwaysShowPaise: true),
      ]),
    );
  }
}
