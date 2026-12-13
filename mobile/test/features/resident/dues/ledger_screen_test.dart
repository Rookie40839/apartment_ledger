import 'dart:typed_data';

import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/ledger_screen.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements DuesRepository {
  _Repo(this.entries);
  final List<LedgerEntry> entries;
  int pdfCalls = 0;
  @override
  Future<List<LedgerEntry>> ledger() async => entries;
  @override
  Future<Uint8List> ledgerPdf() async {
    pdfCalls++;
    throw const ApiError('No flat associated with resident');
  }
}

Future<_Repo> _open(WidgetTester tester, List<LedgerEntry> entries) async {
  final repo = _Repo(entries);
  await tester.pumpWidget(ProviderScope(
    overrides: [duesRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: LedgerScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('entries show charges, payments and the running balance', (tester) async {
    await _open(tester, const [
      LedgerEntry(date: '2026-12-01', description: 'December maintenance', debitPaise: 350000, creditPaise: 0,
          runningBalancePaise: 350000),
      LedgerEntry(date: '2026-12-05', description: '', debitPaise: 0, creditPaise: 350000, runningBalancePaise: 0),
    ]);
    expect(find.text('My ledger'), findsOneWidget);
    expect(find.text('December maintenance'), findsOneWidget);
    expect(find.text('Payment'), findsOneWidget);
    expect(find.text('+'), findsOneWidget);
    expect(find.text('-'), findsOneWidget);
    expect(find.byWidgetPredicate((w) => w is AmountText && w.paise == 350000), findsNWidgets(3));
  });

  testWidgets('Download ledger PDF asks the server and shows its error', (tester) async {
    final repo = await _open(tester, const []);
    expect(find.text('No entries yet.'), findsOneWidget);
    await tester.tap(find.text('Download ledger PDF'));
    await tester.pumpAndSettle();
    expect(repo.pdfCalls, 1);
    expect(find.text('No flat associated with resident'), findsOneWidget);
  });
}
