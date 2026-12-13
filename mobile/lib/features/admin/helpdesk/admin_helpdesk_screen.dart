import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../shared/async_body.dart';
import '../../helpdesk/complaints_screen.dart' show ComplaintStatusChip, shortDate;
import '../../helpdesk/helpdesk_repository.dart';
import 'admin_complaint_screen.dart';
import 'admin_helpdesk_repository.dart';
import '../../../core/theme.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/stat_tile.dart';
import '../../../shared/filter_chips.dart';
import '../../../shared/segmented_tabs.dart';

const _filters = [('ACTIVE', 'Active'), ('RESOLVED', 'Resolved'), ('CLOSED', 'Closed'), ('ALL', 'All')];

bool matchesFilter(Complaint c, String filter) => switch (filter) {
      'ACTIVE' => c.status == 'OPEN' || c.status == 'IN_PROGRESS',
      'RESOLVED' => c.status == 'RESOLVED',
      'CLOSED' => c.status == 'CLOSED',
      _ => true,
    };

class AdminHelpdeskScreen extends ConsumerStatefulWidget {
  const AdminHelpdeskScreen({super.key});
  @override
  ConsumerState<AdminHelpdeskScreen> createState() => _AdminHelpdeskScreenState();
}

class _AdminHelpdeskScreenState extends ConsumerState<AdminHelpdeskScreen> {
  String _filter = 'ACTIVE';

  @override
  Widget build(BuildContext context) {
    // DS4 (ADM-09): Tickets / Analytics. The Kanban view is left out (optional in the prompt).
    return Scaffold(
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
          child: SegmentedTabs<int>(
            segments: const [(0, 'Tickets'), (1, 'Analytics')],
            selected: _tab,
            onChanged: (t) => setState(() => _tab = t),
          ),
        ),
        Expanded(child: _tab == 0 ? _tickets(context) : const HelpdeskAnalyticsView()),
      ]),
    );
  }

  int _tab = 0;

  Widget _tickets(BuildContext context) {
    return Scaffold(
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
          child: FilterChips<String>(options: _filters, selected: _filter, onSelected: (v) => setState(() => _filter = v)),
        ),
        Expanded(
          child: AsyncBody<List<Complaint>>(
            value: ref.watch(adminComplaintsProvider),
            onRetry: () => ref.invalidate(adminComplaintsProvider),
            data: (all) {
              final list = [for (final c in all) if (matchesFilter(c, _filter)) c];
              return RefreshIndicator(
                onRefresh: () async {
                  ref.invalidate(adminComplaintsProvider);
                  await ref.read(adminComplaintsProvider.future);
                },
                child: list.isEmpty
                    ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No complaints here.'))])
                    : ListView.builder(
                        physics: const AlwaysScrollableScrollPhysics(),
                        padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                        itemCount: list.length,
                        itemBuilder: (_, i) {
                          final c = list[i];
                          return Card(
                            child: ListTile(
                              title: Text(c.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                              subtitle: Text('${c.aptCode ?? 'Flat'} · ${c.ticketId ?? ''} · ${shortDate(c.createdAt)}'),
                              trailing: ComplaintStatusChip(c.status),
                              onTap: () => Navigator.of(context).push(
                                  MaterialPageRoute<void>(builder: (_) => AdminComplaintScreen(complaintId: c.id))),
                            ),
                          );
                        },
                      ),
              );
            },
          ),
        ),
      ]),
    );
  }
}


/// DS4 (ADM-09): the Analytics tab, from GET /admin/helpdesk/analytics.
class HelpdeskAnalyticsView extends ConsumerWidget {
  const HelpdeskAnalyticsView({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final names = {
      for (final c in ref.watch(adminComplaintCategoriesProvider).valueOrNull ?? const <ComplaintCategory>[]) c.id: c.name,
    };
    return AsyncBody<HelpdeskAnalytics>(
      value: ref.watch(helpdeskAnalyticsProvider),
      onRetry: () => ref.invalidate(helpdeskAnalyticsProvider),
      data: (a) {
        final byCat = a.openByCategory.entries.toList()..sort((x, y) => y.value.compareTo(x.value));
        final maxCount = byCat.isEmpty ? 1 : byCat.first.value;
        return RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(helpdeskAnalyticsProvider);
            await ref.read(helpdeskAnalyticsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.all(16),
            children: [
              if (a.total == 0)
                const Padding(
                  padding: EdgeInsets.only(top: 60),
                  child: Center(child: Text('No complaints yet.', style: TextStyle(color: AppColors.textMuted))),
                )
              else ...[
                Row(children: [
                  Expanded(child: StatTile(label: 'Open', value: Text('${a.open}'))),
                  const SizedBox(width: 10),
                  Expanded(child: StatTile(label: 'Resolved', value: Text('${a.resolved}'))),
                  const SizedBox(width: 10),
                  Expanded(child: StatTile(label: 'Closed', value: Text('${a.closed}'))),
                ]),
                const SizedBox(height: 10),
                StatTile(
                  label: 'Average time to resolve',
                  value: Text(resolutionLabel(a.averageResolutionHours) ?? 'Not yet'),
                  caption: '${a.total} complaints in all',
                ),
                const SizedBox(height: 16),
                const EyebrowLabel('Open by category'),
                const SizedBox(height: 8),
                if (byCat.isEmpty)
                  const Text('Nothing is open.', style: TextStyle(color: AppColors.textMuted))
                else
                  Card(
                    child: Padding(
                      padding: const EdgeInsets.all(16),
                      child: Column(children: [
                        for (final e in byCat)
                          Padding(
                            padding: const EdgeInsets.symmetric(vertical: 5),
                            child: Row(children: [
                              SizedBox(width: 110, child: Text(names[e.key] ?? 'Other', overflow: TextOverflow.ellipsis)),
                              Expanded(
                                child: ClipRRect(
                                  borderRadius: BorderRadius.circular(AppRadii.pill),
                                  child: LinearProgressIndicator(
                                    value: e.value / maxCount,
                                    minHeight: 8,
                                    backgroundColor: AppColors.actionSoft,
                                    color: AppColors.action,
                                  ),
                                ),
                              ),
                              SizedBox(width: 32, child: Text('${e.value}', textAlign: TextAlign.right)),
                            ]),
                          ),
                      ]),
                    ),
                  ),
              ],
            ],
          ),
        );
      },
    );
  }
}
