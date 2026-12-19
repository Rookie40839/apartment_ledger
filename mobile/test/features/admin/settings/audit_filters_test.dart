import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/settings/audit_log_screen.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements SettingsRepository {
  final asked = <AuditFilter>[];
  @override
  Future<List<AuditEntry>> auditLog([AuditFilter filter = const AuditFilter()]) async {
    asked.add(filter);
    if (filter.module == 'HELPDESK') return const [];
    return [
      AuditEntry(id: 'a1', module: 'ACCOUNTING', action: 'WAIVE_LATE_FEE', actorType: 'ADMIN', actorRole: 'ADMIN',
          createdAt: DateTime(2026, 12, 2, 10)),
    ];
  }
}

void main() {
  test('filter query: only what is set, dates as yyyy-MM-dd', () {
    expect(const AuditFilter().query, isEmpty);
    expect(AuditFilter(module: 'HELPDESK', from: DateTime(2026, 1, 5), to: DateTime(2026, 2, 9)).query,
        {'module': 'HELPDESK', 'from': '2026-01-05', 'to': '2026-02-09'});
  });

  testWidgets('choosing a module asks the server for that module', (tester) async {
    final repo = _Repo();
    await tester.pumpWidget(ProviderScope(
      overrides: [sessionOverride(AppRole.auditor), settingsRepositoryProvider.overrideWithValue(repo)],
      child: const MaterialApp(home: AuditLogScreen()),
    ));
    await tester.pumpAndSettle();
    expect(find.text('Waive late fee'), findsOneWidget);
    expect(find.text('Any date'), findsOneWidget);

    await tester.tap(find.text('All modules'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Helpdesk').last);
    await tester.pumpAndSettle();
    expect(repo.asked.last.module, 'HELPDESK');
    expect(find.text('Nothing matches these filters.'), findsOneWidget);
  });
}
