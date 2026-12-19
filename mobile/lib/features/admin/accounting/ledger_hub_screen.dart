import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../auth/session_provider.dart';
import 'advances_screen.dart';
import 'export_file.dart';
import 'journal_screen.dart';
import 'reports_screens.dart';
import '../../../shared/chrome.dart';

/// Entry point for the books: trial balance and the financial reports.
class LedgerHubScreen extends ConsumerWidget {
  const LedgerHubScreen({super.key});

  void _open(BuildContext context, Widget screen) =>
      Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => screen));

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    // The server lets SUPER_ADMIN, ADMIN and ACCOUNTANT read advances; AUDITOR is refused.
    final canSeeAdvances = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Ledger')),
      body: ListView(children: [
        ListTile(
          leading: const Icon(Icons.balance),
          title: const Text('Trial balance'),
          onTap: () => _open(context, const TrialBalanceScreen()),
        ),
        ListTile(
          leading: const Icon(Icons.trending_up),
          title: const Text('Profit and loss'),
          onTap: () => _open(context, const ProfitLossScreen()),
        ),
        ListTile(
          leading: const Icon(Icons.account_balance),
          title: const Text('Balance sheet'),
          onTap: () => _open(context, const BalanceSheetScreen()),
        ),
        ListTile(
          leading: const Icon(Icons.edit_note),
          title: const Text('Journal entry'),
          subtitle: const Text('Manual debit and credit'),
          onTap: () => _open(context, const JournalListScreen()),
        ),
        if (canSeeAdvances)
          ListTile(
            leading: const Icon(Icons.savings_outlined),
            title: const Text('Resident advances'),
            subtitle: const Text('Credit held for flats, and refunds'),
            onTap: () => _open(context, const AdvancesScreen()),
          ),
        const Divider(),
        ListTile(
          leading: const Icon(Icons.warning_amber_outlined),
          title: const Text('Defaulters'),
          subtitle: const Text('Flats with unpaid bills'),
          onTap: () => _open(context, const DefaultersScreen()),
        ),
        ListTile(
          leading: const Icon(Icons.payments_outlined),
          title: const Text('Collections'),
          subtitle: const Text('Paid per flat'),
          onTap: () => _open(context, const CollectionsScreen()),
        ),
        const Divider(),
        ListTile(
          leading: const Icon(Icons.download_outlined),
          title: const Text('Export full ledger (Excel)'),
          onTap: () => exportFile(context, ref, '/ledger/export', 'ledger.xlsx'),
        ),
      ]),
    );
  }
}
