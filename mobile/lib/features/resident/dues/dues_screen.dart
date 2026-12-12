import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import 'dues_repository.dart';

String monthLabel(String isoDate) {
  final d = DateTime.tryParse(isoDate);
  return d == null ? isoDate : DateFormat('MMMM y').format(d);
}

String dateLabel(String? iso) {
  final d = iso == null ? null : DateTime.tryParse(iso);
  return d == null ? '-' : DateFormat('d MMM y').format(d.toLocal());
}

class StatusChip extends StatelessWidget {
  const StatusChip(this.status, {super.key});
  final String status;

  @override
  Widget build(BuildContext context) {
    final (label, color) = switch (status) {
      'PAID' || 'CONFIRMED' => ('Paid', AppColors.accent),
      'OVERDUE' => ('Overdue', const Color(0xFFDC2626)),
      'PARTIALLY_PAID' => ('Part paid', const Color(0xFFD97706)),
      'VOID' || 'CANCELLED' => ('Void', AppColors.neutral500),
      'FAILED' => ('Failed', const Color(0xFFDC2626)),
      'FLAGGED' => ('Under review', const Color(0xFFD97706)),
      _ => ('Due', AppColors.primary),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(12)),
      child: Text(label, style: TextStyle(color: color, fontSize: 12, fontWeight: FontWeight.w600)),
    );
  }
}

class DuesScreen extends ConsumerWidget {
  const DuesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final value = ref.watch(billsProvider);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Dues'),
        actions: [
          IconButton(
            tooltip: 'Account ledger',
            icon: const Icon(Icons.menu_book_outlined),
            onPressed: () => context.go('/resident/dues/ledger'),
          ),
        ],
      ),
      body: AsyncBody<List<Bill>>(
        value: value,
        onRetry: () => ref.invalidate(billsProvider),
        data: (bills) {
          final credit = ref.watch(advanceBalanceProvider).valueOrNull ?? 0;
          return RefreshIndicator(
            onRefresh: () async {
              ref.invalidate(advanceBalanceProvider);
              ref.invalidate(billsProvider);
              await ref.read(billsProvider.future);
            },
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.all(16),
              children: [
                if (credit > 0) AdvanceCreditCard(balancePaise: credit),
                if (bills.isEmpty)
                  const Padding(padding: EdgeInsets.only(top: 120), child: Center(child: Text('No bills yet.')))
                else
                  for (final b in bills) _BillTile(b),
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

class _BillTile extends StatelessWidget {
  const _BillTile(this.bill);
  final Bill bill;

  @override
  Widget build(BuildContext context) {
    return Card(
      child: ListTile(
        onTap: () => context.go('/resident/dues/bill/${bill.id}'),
        title: Text(monthLabel(bill.billingMonth)),
        subtitle: Text(bill.isPaid ? 'Paid in full' : 'Due ${dateLabel(bill.dueDate)}'),
        trailing: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            Text(formatPaise(bill.isPaid ? bill.totalPaise : bill.outstandingPaise),
                style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 4),
            StatusChip(bill.status),
          ],
        ),
      ),
    );
  }
}
