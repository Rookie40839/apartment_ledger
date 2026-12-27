import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/role.dart';
import '../../../shared/async_body.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import 'settings_repository.dart';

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
  ('PEOPLE', 'Flats and invites'),
  ('SETTINGS', 'Settings'),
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
    final day = DateFormat('d MMM y');
    final provider = auditLogProvider(_filter);
    final filtered = _filter != const AuditFilter();
    return Scaffold(
      body: RefreshIndicator(
        onRefresh: () => ref.refresh(provider.future),
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: staggered([
            const PageHeader(
              eyebrow: 'Settings · Admin',
              title: 'Audit log',
              subtitle: 'Every change, who made it, and when.',
            ),
            const AdStrip(placement: AdPlacement.top, screen: 'AUDIT'),
            const SizedBox(height: 12),
            Row(children: [
              Expanded(
                child: DropdownButtonFormField<String?>(
                  initialValue: _filter.module,
                  isExpanded: true,
                  items: [
                    for (final (v, l) in auditModules)
                      DropdownMenuItem(value: v, child: Text(v == null ? 'All modules' : l)),
                  ],
                  onChanged: (m) => setState(() => _filter = AuditFilter(module: m, from: _filter.from, to: _filter.to)),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: InkWell(
                  onTap: _pickRange,
                  child: InputDecorator(
                    decoration: InputDecoration(
                      suffixIcon: _filter.from == null
                          ? const Icon(LucideIcons.calendarDays, size: 18)
                          : IconButton(
                              tooltip: 'Clear dates',
                              icon: const Icon(LucideIcons.x, size: 16),
                              onPressed: () => setState(() => _filter = AuditFilter(module: _filter.module)),
                            ),
                    ),
                    child: Text(
                      _filter.from == null ? 'Any date' : '${day.format(_filter.from!)} – ${day.format(_filter.to!)}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ),
                ),
              ),
            ]),
            const SizedBox(height: 12),
            AsyncBodyInline<List<AuditEntry>>(
              value: ref.watch(provider),
              onRetry: () => ref.invalidate(provider),
              data: (list) => list.isEmpty
                  ? AppCard(
                      child: Text(filtered ? 'Nothing matches these filters.' : 'No activity recorded yet.',
                          style: const TextStyle(color: AppColors.textMuted)))
                  : AppCard(
                      padding: EdgeInsets.zero,
                      child: SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          _row(const ['TIMESTAMP', 'ROLE', 'MODULE', 'ACTION', 'APT CODE'], header: true),
                          for (final e in list)
                            _row([
                              DateFormat('d MMM HH:mm').format(e.createdAt.toLocal()),
                              actorLabel(e),
                              humanizeCode(e.module),
                              humanizeCode(e.action),
                              e.aptCode ?? '',
                            ]),
                        ]),
                      ),
                    ),
            ),
            const SizedBox(height: 10),
            const Text('The log is read-only. Nobody can edit or delete an entry.',
                style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
            const SizedBox(height: 12),
            const AdStrip(placement: AdPlacement.bottom, screen: 'AUDIT'),
          ]),
        ),
      ),
    );
  }

  static const _widths = [100.0, 96.0, 100.0, 170.0, 100.0];

  Widget _row(List<String> cells, {bool header = false}) {
    final style = header
        ? const TextStyle(fontFamily: AppFonts.mono, fontSize: 10.5, letterSpacing: 0.6, color: AppColors.textMuted)
        : const TextStyle(fontSize: 13, color: AppColors.text);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
      decoration: const BoxDecoration(border: Border(bottom: BorderSide(color: Color(0xFFEDF1EE)))),
      child: Row(children: [
        for (var i = 0; i < cells.length; i++)
          SizedBox(
            width: _widths[i],
            child: i == 4 && !header && cells[i].isNotEmpty
                ? Align(alignment: Alignment.centerLeft, child: AptCodeTag(cells[i]))
                : Text(cells[i], style: style, maxLines: 2, overflow: TextOverflow.ellipsis),
          ),
      ]),
    );
  }
}
