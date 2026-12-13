import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/async_body.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/page_header.dart';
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

/// DS3 (RES-06): my complaints, newest first, with a dark "Raise new complaint" button.
class ComplaintsScreen extends ConsumerWidget {
  const ComplaintsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      floatingActionButton: DarkPillFab(
        label: 'Raise new complaint',
        onPressed: () => context.go('/resident/helpdesk/new'),
      ),
      body: AsyncBody<List<Complaint>>(
        value: ref.watch(complaintsProvider),
        onRetry: () => ref.invalidate(complaintsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () => ref.refresh(complaintsProvider.future),
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 96),
            children: [
              const AdStrip(placement: AdPlacement.top, screen: 'HELPDESK'),
              const SizedBox(height: 6),
              const PageHeader(title: 'Helpdesk', subtitle: 'Your complaints and where each one stands.'),
              if (list.isEmpty)
                const Padding(padding: EdgeInsets.only(top: 80), child: Center(child: Text('No complaints yet.')))
              else
                for (final c in list)
                  NavCard(
                    icon: Icons.support_agent_outlined,
                    title: c.title,
                    subtitle: [if (c.ticketId != null) c.ticketId!, shortDate(c.createdAt)].join(' · '),
                    trailing: ComplaintStatusChip(c.status),
                    onTap: () => context.go('/resident/helpdesk/c/${c.id}'),
                  ),
            ],
          ),
        ),
      ),
    );
  }
}
