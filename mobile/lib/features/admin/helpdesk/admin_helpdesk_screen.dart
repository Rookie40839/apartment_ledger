import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../shared/async_body.dart';
import '../../helpdesk/complaints_screen.dart' show ComplaintStatusChip;
import '../../helpdesk/helpdesk_repository.dart';
import '../../auth/session_provider.dart';
import 'admin_complaint_screen.dart';
import 'complaint_categories_view.dart';
import 'admin_helpdesk_repository.dart';
import '../../../core/paging.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../../shared/stat_tile.dart';
import '../../../shared/filter_chips.dart';
import '../../../shared/debouncer.dart';
import '../../../shared/pager.dart';
import '../../../shared/segmented_tabs.dart';

const _filters = [
  ('ALL', 'All'),
  ('OPEN', 'Open'),
  ('IN_PROGRESS', 'In progress'),
  ('RESOLVED', 'Resolved'),
  ('CLOSED', 'Closed'),
];

class AdminHelpdeskScreen extends ConsumerStatefulWidget {
  const AdminHelpdeskScreen({super.key});
  @override
  ConsumerState<AdminHelpdeskScreen> createState() => _AdminHelpdeskScreenState();
}

class _AdminHelpdeskScreenState extends ConsumerState<AdminHelpdeskScreen> {
  String _filter = 'ALL';
  String? _category;
  String _apt = '';
  int _page = 0;
  final _typing = Debouncer();

  @override
  void dispose() {
    _typing.dispose();
    super.dispose();
  }

  /// A new filter starts at the first page.
  void _show(VoidCallback change) => setState(() {
        change();
        _page = 0;
      });

  int _tab = 0;

  // DS4 (ADM-09): Tickets / Analytics. The Kanban view is left out (optional in the prompt).
  @override
  Widget build(BuildContext context) {
    final canManage = ref.watch(sessionProvider).valueOrNull?.role.canManageCommunity ?? false;
    final header = <Widget>[
      const PageHeader(
        eyebrow: 'Helpdesk · Admin',
        title: 'Helpdesk',
        subtitle: 'Every society complaint. Apt code on every ticket.',
      ),
      const AdStrip(placement: AdPlacement.top, screen: 'HELPDESK'),
      const SizedBox(height: 12),
      SegmentedTabs<int>(
        segments: [(0, 'Tickets'), (1, 'Analytics'), if (canManage) (2, 'Categories')],
        selected: _tab,
        onChanged: (t) => setState(() => _tab = t),
      ),
      const SizedBox(height: 12),
    ];
    return Scaffold(
      body: AnimatedSwitcher(
        duration: Motion.enabled(context) ? const Duration(milliseconds: 220) : Duration.zero,
        child: switch (_tab) {
          0 => KeyedSubtree(key: const ValueKey(0), child: _tickets(context, header)),
          2 when canManage => ComplaintCategoriesView(key: const ValueKey(2), header: header),
          _ => HelpdeskAnalyticsView(key: const ValueKey(1), header: header),
        },
      ),
    );
  }

  Widget _tickets(BuildContext context, List<Widget> header) {
    final cats = ref.watch(adminComplaintCategoriesProvider).valueOrNull ?? const <ComplaintCategory>[];
    final names = {for (final c in cats) c.id: c.name};
    final counts = ref.watch(helpdeskAnalyticsProvider).valueOrNull;
    final avg = counts?.averageResolutionHours;
    final query = (status: _filter == 'ALL' ? null : _filter, categoryId: _category, search: _apt, page: _page);
    Widget stat(String label, Widget value) => Expanded(child: StatTile(label: label, value: value));
    Widget count(int? n) => n == null ? const Text('–') : StatCount(n);
    return RefreshIndicator(
      onRefresh: () async {
        ref.invalidate(adminComplaintsProvider);
        ref.invalidate(helpdeskAnalyticsProvider);
        await ref.read(adminComplaintsProvider(query).future);
      },
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
        children: staggered([
          ...header,
          IntrinsicHeight(
            child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              stat('Open', count(counts?.open)),
              const SizedBox(width: 8),
              stat('In progress', count(counts?.inProgress)),
              const SizedBox(width: 8),
              stat('Resolved', count(counts?.resolved)),
              const SizedBox(width: 8),
              stat('Avg days',
                  avg == null ? const Text('–') : CountUpText(avg / 24, decimals: 1)),
            ]),
          ),
          const SizedBox(height: 12),
          Row(children: [
            Expanded(
              child: DropdownButtonFormField<String?>(
                initialValue: _category,
                isExpanded: true,
                items: [
                  const DropdownMenuItem(value: null, child: Text('All categories')),
                  for (final c in cats) DropdownMenuItem(value: c.id, child: Text(c.name)),
                ],
                onChanged: (v) => _show(() => _category = v),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: TextField(
                decoration: const InputDecoration(hintText: 'Apt code'),
                onChanged: (v) => _typing(() => _show(() => _apt = v.trim())),
              ),
            ),
          ]),
          const SizedBox(height: 12),
          FilterChips<String>(options: _filters, selected: _filter, onSelected: (v) => _show(() => _filter = v)),
          const SizedBox(height: 12),
          AsyncBodyInline<PageOf<Complaint>>(
            value: ref.watch(adminComplaintsProvider(query)),
            onRetry: () {
              ref.invalidate(adminComplaintsProvider);
              ref.invalidate(helpdeskAnalyticsProvider);
            },
            data: (found) => found.items.isEmpty
                ? const AppCard(child: Text('No complaints here.', style: TextStyle(color: AppColors.textMuted)))
                : Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    AppCard(
                      padding: EdgeInsets.zero,
                      child: SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          const _TicketRow.header(),
                          for (final c in found.items)
                            _TicketRow(
                              c: c,
                              category: names[c.categoryId] ?? '',
                              onTap: () => Navigator.of(context).push(
                                  MaterialPageRoute<void>(builder: (_) => AdminComplaintScreen(complaintId: c.id))),
                            ),
                        ]),
                      ),
                    ),
                    Pager(page: found, onPage: (p) => setState(() => _page = p)),
                  ]),
          ),
          const SizedBox(height: 10),
          const Text('Residents are notified on every status change. Resolving needs notes.',
              style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
          const SizedBox(height: 12),
          const AdStrip(placement: AdPlacement.bottom, screen: 'HELPDESK'),
        ]),
      ),
    );
  }
}

const _ticketCols = [130.0, 104.0, 170.0, 100.0, 96.0];

class _TicketRow extends StatelessWidget {
  const _TicketRow({required Complaint this.c, required this.category, required this.onTap});
  const _TicketRow.header()
      : c = null,
        category = '',
        onTap = null;
  final Complaint? c;
  final String category;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    const head = TextStyle(fontFamily: AppFonts.mono, fontSize: 10.5, letterSpacing: 0.6, color: AppColors.textMuted);
    const body = TextStyle(fontSize: 13, color: AppColors.text);
    Widget cell(int i, Widget w) => SizedBox(width: _ticketCols[i], child: Align(alignment: Alignment.centerLeft, child: w));
    final c = this.c;
    return InkWell(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
        decoration: const BoxDecoration(border: Border(bottom: BorderSide(color: Color(0xFFEDF1EE)))),
        child: Row(
          children: c == null
              ? [
                  cell(0, const Text('TICKET', style: head)),
                  cell(1, const Text('APT CODE', style: head)),
                  cell(2, const Text('TITLE', style: head)),
                  cell(3, const Text('CATEGORY', style: head)),
                  cell(4, const Text('STATUS', style: head)),
                ]
              : [
                  cell(0, Text(c.ticketId ?? '-', style: const TextStyle(fontFamily: AppFonts.mono, fontSize: 12))),
                  cell(1, AptCodeTag(c.aptCode ?? '-')),
                  cell(2, Text(c.title, style: body, maxLines: 1, overflow: TextOverflow.ellipsis)),
                  cell(3, Text(category, style: body, overflow: TextOverflow.ellipsis)),
                  cell(4, ComplaintStatusChip(c.status)),
                ],
        ),
      ),
    );
  }
}

/// DS4 (ADM-09): the Analytics tab, from GET /admin/helpdesk/analytics.
class HelpdeskAnalyticsView extends ConsumerWidget {
  const HelpdeskAnalyticsView({super.key, this.header = const []});
  final List<Widget> header;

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
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              ...header,
              if (a.total == 0)
                const Padding(
                  padding: EdgeInsets.only(top: 60),
                  child: Center(child: Text('No complaints yet.', style: TextStyle(color: AppColors.textMuted))),
                )
              else ...[
                Row(children: [
                  Expanded(child: StatTile(label: 'Open', value: StatCount(a.open))),
                  const SizedBox(width: 10),
                  Expanded(child: StatTile(label: 'Resolved', value: StatCount(a.resolved))),
                  const SizedBox(width: 10),
                  Expanded(child: StatTile(label: 'Closed', value: StatCount(a.closed))),
                ]),
                const SizedBox(height: 10),
                StatTile(
                  label: 'Average time to resolve',
                  value: Text(resolutionLabel(a.averageResolutionHours) ?? 'Not yet'),
                  caption: '${a.total} complaints in all',
                ),
                const SizedBox(height: 16),
                const SectionHeader('Open by category'),
                if (byCat.isEmpty)
                  const Text('Nothing is open.', style: TextStyle(color: AppColors.textMuted))
                else
                  AppCard(
                      child: Column(children: [
                        for (final e in byCat)
                          Padding(
                            padding: const EdgeInsets.symmetric(vertical: 5),
                            child: Row(children: [
                              SizedBox(width: 110, child: Text(names[e.key] ?? 'Other', overflow: TextOverflow.ellipsis)),
                              Expanded(
                                child: AnimatedBar(value: e.value / maxCount, height: 8, background: AppColors.actionSoft),
                              ),
                              SizedBox(width: 32, child: Text('${e.value}', textAlign: TextAlign.right)),
                            ]),
                          ),
                      ]),
                  ),
              ],
            ],
          ),
        );
      },
    );
  }
}
