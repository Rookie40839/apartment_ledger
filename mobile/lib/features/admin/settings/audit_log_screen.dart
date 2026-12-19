import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/role.dart';
import '../../../shared/async_body.dart';
import '../../../shared/filter_chips.dart';
import 'settings_repository.dart';
import '../../../shared/chrome.dart';

/// "CREATE_NOTICE" -> "Create notice".
String humanizeCode(String code) {
  final words = code.trim().toLowerCase().replaceAll('_', ' ');
  return words.isEmpty ? code : words[0].toUpperCase() + words.substring(1);
}

/// Who did it. ADMIN and SUPER_ADMIN both read "Admin"; system jobs have no role.
String actorLabel(AuditEntry e) => switch (AppRole.parse(e.actorRole)) {
      AppRole.admin || AppRole.superAdmin => 'Admin',
      AppRole.accountant => 'Accountant',
      AppRole.auditor => 'Auditor',
      AppRole.resident => 'Resident',
      null => humanizeCode(e.actorType),
    };

/// The modules the server's @Auditable actions record (DS4 SYS-02 filter chips).
const auditModules = [
  (null, 'All'),
  ('ACCOUNTING', 'Accounting'),
  ('COMMUNITY', 'Community'),
  ('HELPDESK', 'Helpdesk'),
  ('DOCUMENTS', 'Documents'),
  ('AUTH', 'Sign-in'),
  ('ACCOUNT', 'Account'),
  ('PLATFORM', 'Platform'),
];

/// Read-only for every role: the server has no write endpoint for the audit log.
class AuditLogScreen extends ConsumerStatefulWidget {
  const AuditLogScreen({super.key});

  @override
  ConsumerState<AuditLogScreen> createState() => _AuditLogScreenState();
}

class _AuditLogScreenState extends ConsumerState<AuditLogScreen> {
  AuditFilter _filter = const AuditFilter();

  Future<void> _pickRange() async {
    final now = DateTime.now();
    final r = await showDateRangePicker(
      context: context,
      firstDate: DateTime(2020),
      lastDate: DateTime(now.year, now.month, now.day),
      initialDateRange: _filter.from == null ? null : DateTimeRange(start: _filter.from!, end: _filter.to!),
    );
    if (r != null) setState(() => _filter = AuditFilter(module: _filter.module, from: r.start, to: r.end));
  }

  @override
  Widget build(BuildContext context) {
    final fmt = DateFormat('d MMM y, h:mm a');
    final day = DateFormat('d MMM y');
    final provider = auditLogProvider(_filter);
    final filtered = _filter != const AuditFilter();
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Audit log')),
      body: Column(children: [
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
          child: FilterChips<String?>(
            options: auditModules,
            selected: _filter.module,
            onSelected: (m) => setState(() => _filter = AuditFilter(module: m, from: _filter.from, to: _filter.to)),
          ),
        ),
        ListTile(
          dense: true,
          leading: const Icon(Icons.date_range),
          title: Text(_filter.from == null ? 'Any date' : '${day.format(_filter.from!)} – ${day.format(_filter.to!)}'),
          trailing: _filter.from == null
              ? null
              : IconButton(
                  tooltip: 'Clear dates',
                  icon: const Icon(Icons.close),
                  onPressed: () => setState(() => _filter = AuditFilter(module: _filter.module)),
                ),
          onTap: _pickRange,
        ),
        const Divider(height: 1),
        Expanded(child: _list(provider, fmt, filtered)),
      ]),
    );
  }

  Widget _list(AutoDisposeFutureProvider<List<AuditEntry>> provider, DateFormat fmt, bool filtered) {
    return AsyncBody<List<AuditEntry>>(
      value: ref.watch(provider),
      onRetry: () => ref.invalidate(provider),
      data: (list) => RefreshIndicator(
        onRefresh: () => ref.refresh(provider.future),
        child: list.isEmpty
            ? ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: [
                  Padding(
                    padding: const EdgeInsets.all(32),
                    child:
                        Center(child: Text(filtered ? 'Nothing matches these filters.' : 'No activity recorded yet.')),
                  ),
                ],
              )
            : ListView.separated(
                physics: const AlwaysScrollableScrollPhysics(),
                itemCount: list.length,
                separatorBuilder: (_, __) => const Divider(height: 1),
                itemBuilder: (_, i) {
                  final e = list[i];
                  return ListTile(
                    title: Text(humanizeCode(e.action)),
                    subtitle: Text([
                      humanizeCode(e.module),
                      actorLabel(e),
                      if (e.aptCode != null) e.aptCode!,
                      fmt.format(e.createdAt.toLocal()),
                    ].join(' · ')),
                  );
                },
              ),
      ),
    );
  }
}
