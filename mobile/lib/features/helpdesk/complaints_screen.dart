import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'helpdesk_repository.dart';

class ComplaintStatusChip extends StatelessWidget {
  const ComplaintStatusChip(this.status, {super.key});
  final String status;

  @override
  Widget build(BuildContext context) {
    final (label, color) = switch (status) {
      'IN_PROGRESS' => ('In progress', const Color(0xFFD97706)),
      'RESOLVED' => ('Resolved', AppColors.accent),
      'CLOSED' => ('Closed', AppColors.neutral500),
      _ => ('Open', AppColors.primary),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(12)),
      child: Text(label, style: TextStyle(color: color, fontSize: 12, fontWeight: FontWeight.w600)),
    );
  }
}

String shortDate(DateTime? d) => d == null ? '-' : DateFormat('d MMM y').format(d.toLocal());

class ComplaintsScreen extends ConsumerWidget {
  const ComplaintsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Helpdesk')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => context.go('/resident/helpdesk/new'),
        icon: const Icon(Icons.add),
        label: const Text('New complaint'),
      ),
      body: AsyncBody<List<Complaint>>(
        value: ref.watch(complaintsProvider),
        onRetry: () => ref.invalidate(complaintsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () => ref.refresh(complaintsProvider.future),
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 120), Center(child: Text('No complaints yet.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 88),
                  itemCount: list.length,
                  itemBuilder: (_, i) {
                    final c = list[i];
                    return Card(
                      child: ListTile(
                        onTap: () => context.go('/resident/helpdesk/c/${c.id}'),
                        title: Text(c.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                        subtitle: Text('${c.ticketId ?? ''} · ${shortDate(c.createdAt)}'),
                        trailing: ComplaintStatusChip(c.status),
                      ),
                    );
                  },
                ),
        ),
      ),
    );
  }
}
