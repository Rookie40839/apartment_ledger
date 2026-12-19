import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/async_body.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/page_header.dart';
import 'helpdesk_repository.dart';
import '../../shared/filter_chips.dart';
import '../../shared/motion.dart';

class ComplaintStatusChip extends StatelessWidget {
  const ComplaintStatusChip(this.status, {super.key});
  final String status;

  @override
  Widget build(BuildContext context) {
    final (label, tone) = switch (status) {
      'IN_PROGRESS' => ('In progress', PillTone.blue),
      'RESOLVED' => ('Resolved', PillTone.green),
      'CLOSED' => ('Closed', PillTone.grey),
      _ => ('Open', PillTone.amber),
    };
    return StatusPill(label, tone: tone);
  }
}

String shortDate(DateTime? d) => d == null ? '-' : DateFormat('d MMM y').format(d.toLocal());

/// The chips above the complaint list.
enum ComplaintFilter { all, open, inProgress, resolved }

bool complaintFilterMatches(Complaint c, ComplaintFilter f) => switch (f) {
      ComplaintFilter.all => true,
      ComplaintFilter.open => c.status == 'OPEN',
      ComplaintFilter.inProgress => c.status == 'IN_PROGRESS',
      ComplaintFilter.resolved => c.status == 'RESOLVED' || c.status == 'CLOSED',
    };

/// DS3 (RES-06): my complaints, newest first, with a dark "Raise new complaint" button.
class ComplaintsScreen extends ConsumerStatefulWidget {
  const ComplaintsScreen({super.key});

  @override
  ConsumerState<ComplaintsScreen> createState() => _ComplaintsScreenState();
}

class _ComplaintsScreenState extends ConsumerState<ComplaintsScreen> {
  ComplaintFilter _filter = ComplaintFilter.all;

  @override
  Widget build(BuildContext context) {
    final categories = {for (final c in ref.watch(categoriesProvider).valueOrNull ?? const <ComplaintCategory>[]) c.id: c.name};
    return Scaffold(
      floatingActionButton: DarkPillFab(
        label: 'Raise new complaint',
        onPressed: () => context.go('/resident/helpdesk/new'),
      ),
      body: AsyncBody<List<Complaint>>(
        value: ref.watch(complaintsProvider),
        onRetry: () => ref.invalidate(complaintsProvider),
        data: (list) {
          final shown = list.where((c) => complaintFilterMatches(c, _filter)).toList();
          return RefreshIndicator(
            onRefresh: () => ref.refresh(complaintsProvider.future),
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 96),
              children: staggered([
                const PageHeader(
                    eyebrow: 'Helpdesk · Resident', title: 'My complaints', subtitle: 'Track every ticket you have raised.'),
                const AdStrip(placement: AdPlacement.top, screen: 'HELPDESK'),
                const SizedBox(height: 10),
                FilterChips<ComplaintFilter>(
                  options: const [
                    (ComplaintFilter.all, 'All'),
                    (ComplaintFilter.open, 'Open'),
                    (ComplaintFilter.inProgress, 'In progress'),
                    (ComplaintFilter.resolved, 'Resolved'),
                  ],
                  selected: _filter,
                  onSelected: (f) => setState(() => _filter = f),
                ),
                const SizedBox(height: 14),
                if (list.isEmpty)
                  const Padding(padding: EdgeInsets.only(top: 80), child: Center(child: Text('No complaints yet.')))
                else if (shown.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(top: 40),
                    child: Center(child: Text('No complaints match this filter.', style: TextStyle(color: AppColors.textMuted))),
                  )
                else
                  for (final c in shown) ComplaintCard(complaint: c, category: categories[c.categoryId]),
              ]),
            ),
          );
        },
      ),
    );
  }
}

/// RES-06: ticket number and status, the title, the category and date, and a chevron that
/// opens the description in place. Tapping the card opens the complaint.
class ComplaintCard extends StatefulWidget {
  const ComplaintCard({super.key, required this.complaint, this.category});
  final Complaint complaint;
  final String? category;

  @override
  State<ComplaintCard> createState() => _ComplaintCardState();
}

class _ComplaintCardState extends State<ComplaintCard> {
  bool _open = false;

  @override
  Widget build(BuildContext context) {
    final c = widget.complaint;
    return AppCard(
      margin: const EdgeInsets.only(bottom: 12),
      onTap: () => context.go('/resident/helpdesk/c/${c.id}'),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Expanded(
            child: Text(c.ticketId ?? '',
                style: const TextStyle(fontFamily: AppFonts.mono, fontSize: 12, color: AppColors.textMuted)),
          ),
          ComplaintStatusChip(c.status),
        ]),
        const SizedBox(height: 8),
        Text(c.title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: AppColors.text)),
        const SizedBox(height: 8),
        Row(children: [
          if (widget.category != null) ...[TagChip(widget.category!), const SizedBox(width: 8)],
          Text(DateFormat('d MMM').format(c.createdAt.toLocal()),
              style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
          const Spacer(),
          InkResponse(
            radius: 18,
            onTap: () => setState(() => _open = !_open),
            child: AnimatedRotation(
              turns: _open ? 0.5 : 0,
              duration: Motion.fast,
              child: const Icon(LucideIcons.chevronDown, size: 18, color: AppColors.textMuted),
            ),
          ),
        ]),
        AnimatedSize(
          duration: Motion.medium,
          curve: Motion.curve,
          alignment: Alignment.topCenter,
          child: _open
              ? Padding(
                  padding: const EdgeInsets.only(top: 10),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Divider(),
                    const SizedBox(height: 8),
                    Text(c.description, style: const TextStyle(fontSize: 13, color: AppColors.textMuted, height: 1.4)),
                    if (c.resolutionNotes != null && c.resolutionNotes!.isNotEmpty) ...[
                      const SizedBox(height: 8),
                      Text('Resolution: ${c.resolutionNotes!}',
                          style: const TextStyle(fontSize: 13, color: AppColors.forest, height: 1.4)),
                    ],
                  ]),
                )
              : const SizedBox(width: double.infinity),
        ),
      ]),
    );
  }
}
