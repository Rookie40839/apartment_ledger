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
        data: (bills) => RefreshIndicator(
          onRefresh: () => ref.refresh(billsProvider.future),
          child: bills.isEmpty
              ? ListView(children: const [SizedBox(height: 120), Center(child: Text('No bills yet.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.all(16),
                  itemCount: bills.length,
                  itemBuilder: (_, i) => _BillTile(bills[i]),
                ),
        ),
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
