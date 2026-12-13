import 'dart:typed_data';

import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/export_file.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements AccountingRepository {
  final paths = <String>[];
  @override
  Future<Uint8List> export(String path) async {
    paths.add(path);
    throw const ApiError('stop here'); // no file is written in tests
  }
}

void main() {
  testWidgets('Excel and PDF buttons ask for /export and /pdf with the same query', (tester) async {
    final repo = _Repo();
    await tester.pumpWidget(ProviderScope(
      overrides: [accountingRepositoryProvider.overrideWithValue(repo)],
      child: MaterialApp(
        home: Scaffold(
          appBar: AppBar(actions: const [
            ExportButtons(path: '/reports/pnl', name: 'pnl', query: 'from=2026-12-01&to=2026-12-13'),
          ]),
        ),
      ),
    ));
    await tester.tap(find.byTooltip('Download Excel'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Download PDF'));
    await tester.pumpAndSettle();
    expect(repo.paths, ['/reports/pnl/export?from=2026-12-01&to=2026-12-13', '/reports/pnl/pdf?from=2026-12-01&to=2026-12-13']);
  });
}
