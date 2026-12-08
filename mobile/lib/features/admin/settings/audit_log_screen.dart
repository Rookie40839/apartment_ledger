import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/role.dart';
import '../../../shared/async_body.dart';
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

/// Read-only for every role: the server has no write endpoint for the audit log.
class AuditLogScreen extends ConsumerWidget {
  const AuditLogScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final fmt = DateFormat('d MMM y, h:mm a');
    return Scaffold(
      appBar: AppBar(title: const Text('Audit log')),
      body: AsyncBody<List<AuditEntry>>(
        value: ref.watch(auditLogProvider),
        onRetry: () => ref.invalidate(auditLogProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () => ref.refresh(auditLogProvider.future),
          child: list.isEmpty
              ? ListView(
                  physics: const AlwaysScrollableScrollPhysics(),
                  children: const [
                    Padding(padding: EdgeInsets.all(32), child: Center(child: Text('No activity recorded yet.'))),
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
      ),
    );
  }
}
