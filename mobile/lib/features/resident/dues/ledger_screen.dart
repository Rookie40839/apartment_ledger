import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import 'dues_repository.dart';
import 'dues_screen.dart';

/// The flat's account: charges (debit), payments (credit) and the running balance.
class LedgerScreen extends ConsumerWidget {
  const LedgerScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Account ledger')),
      body: AsyncBody<List<LedgerEntry>>(
        value: ref.watch(ledgerProvider),
        onRetry: () => ref.invalidate(ledgerProvider),
        data: (entries) => RefreshIndicator(
          onRefresh: () => ref.refresh(ledgerProvider.future),
          child: entries.isEmpty
              ? ListView(children: const [SizedBox(height: 120), Center(child: Text('No entries yet.'))])
              : ListView.separated(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.all(16),
                  itemCount: entries.length,
                  separatorBuilder: (_, __) => const Divider(height: 1),
                  itemBuilder: (_, i) => _EntryTile(entries[i]),
                ),
        ),
      ),
    );
  }
}

class _EntryTile extends StatelessWidget {
  const _EntryTile(this.e);
  final LedgerEntry e;

  @override
  Widget build(BuildContext context) {
    final isCredit = e.creditPaise > 0;
    final amount = isCredit ? e.creditPaise : e.debitPaise;
    return ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(e.description.isEmpty ? (isCredit ? 'Payment' : 'Charge') : e.description),
      subtitle: Text('${dateLabel(e.date)} · Balance ${formatPaise(e.runningBalancePaise)}'),
      trailing: Text(
        '${isCredit ? '+' : '-'}${formatPaise(amount)}',
        style: TextStyle(fontWeight: FontWeight.w600, color: isCredit ? AppColors.accent : AppColors.neutral900),
      ),
    );
  }
}
