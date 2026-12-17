import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/journal_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements AccountingRepository {
  final posted = <Map<String, Object?>>[];
  List<Journal> existing = const [];

  @override
  Future<List<Journal>> journals() async => existing;

  @override
  Future<void> addJournal({
    required String debitAccount,
    required String creditAccount,
    required int amountPaise,
    required String description,
  }) async {
    posted.add({
      'debit': debitAccount,
      'credit': creditAccount,
      'paise': amountPaise,
      'description': description,
    });
  }
}

Future<_Repo> _openForm(WidgetTester tester) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [
      sessionOverride(AppRole.accountant),
      accountingRepositoryProvider.overrideWithValue(repo),
    ],
    child: const MaterialApp(home: JournalFormScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
}

Future<void> _pick(WidgetTester tester, String field, String option) async {
  await tester.tap(find.byKey(ValueKey(field)));
  await tester.pumpAndSettle();
  await tester.tap(find.text(option).last);
  await tester.pumpAndSettle();
}

Future<void> _submit(WidgetTester tester) async {
  await tester.ensureVisible(find.text('Review and post'));
  await tester.tap(find.text('Review and post'));
  await tester.pumpAndSettle();
}

void main() {
  for (final (typed, paise) in [('1250.5', 125050), ('0.01', 1), ('10', 1000), ('99999.99', 9999999)]) {
    testWidgets('rupees "$typed" are sent as $paise paise', (tester) async {
      final repo = await _openForm(tester);
      await _pick(tester, 'Debit account', 'Expense');
      await _pick(tester, 'Credit account', 'Bank');
      await tester.enterText(find.widgetWithText(TextField, 'Amount (₹)'), typed);
      await tester.enterText(find.widgetWithText(TextField, 'Description'), 'Diesel for generator');
      await _submit(tester);

      expect(find.text('Post this journal?'), findsOneWidget);
      await tester.tap(find.text('Post'));
      await tester.pumpAndSettle();

      expect(repo.posted.single['paise'], paise);
      expect(repo.posted.single['debit'], 'EXPENSE');
      expect(repo.posted.single['credit'], 'BANK');
    });
  }

  for (final bad in ['abc', '-5', '1.234', '0', '']) {
    testWidgets('amount "$bad" is refused and never sent', (tester) async {
      final repo = await _openForm(tester);
      await _pick(tester, 'Debit account', 'Expense');
      await _pick(tester, 'Credit account', 'Bank');
      await tester.enterText(find.widgetWithText(TextField, 'Amount (₹)'), bad);
      await tester.enterText(find.widgetWithText(TextField, 'Description'), 'x');
      await _submit(tester);

      expect(find.text('Post this journal?'), findsNothing);
      expect(repo.posted, isEmpty);
    });
  }

  testWidgets('the confirm dialog shows both legs with the amount', (tester) async {
    await _openForm(tester);
    await _pick(tester, 'Debit account', 'Expense');
    await _pick(tester, 'Credit account', 'Bank');
    await tester.enterText(find.widgetWithText(TextField, 'Amount (₹)'), '1500');
    await tester.enterText(find.widgetWithText(TextField, 'Description'), 'x');
    await _submit(tester);

    expect(find.text('Debit  Expense  ₹1,500.00'), findsOneWidget);
    expect(find.text('Credit  Bank  ₹1,500.00'), findsOneWidget);
  });

  testWidgets('flat dues and credit are not offered: the server keeps them with the bills', (tester) async {
    await _openForm(tester);
    await tester.tap(find.byKey(const ValueKey('Debit account')));
    await tester.pumpAndSettle();
    expect(find.text('Manual adjustment'), findsOneWidget);
    expect(find.textContaining('flat dues'), findsNothing);
    expect(find.textContaining('flat credit'), findsNothing);
    expect(journalAccountLabel('ACCOUNTS_RECEIVABLE'), 'Accounts receivable (flat dues)'); // older journals
  });

  testWidgets('same account on both sides is refused', (tester) async {
    final repo = await _openForm(tester);
    await _pick(tester, 'Debit account', 'Bank');
    await _pick(tester, 'Credit account', 'Bank');
    await tester.enterText(find.widgetWithText(TextField, 'Amount (₹)'), '10');
    await tester.enterText(find.widgetWithText(TextField, 'Description'), 'x');
    await _submit(tester);

    expect(find.text('Debit and credit accounts must be different.'), findsOneWidget);
    expect(repo.posted, isEmpty);
  });

  testWidgets('auditor sees the list but cannot add an entry', (tester) async {
    final repo = _Repo()
      ..existing = const [
        Journal(id: 'j1', entryDate: '2026-12-01', debitAccount: 'EXPENSE', creditAccount: 'BANK', amountPaise: 50000, description: 'Diesel'),
      ];
    await tester.pumpWidget(ProviderScope(
      overrides: [sessionOverride(AppRole.auditor), accountingRepositoryProvider.overrideWithValue(repo)],
      child: const MaterialApp(home: JournalListScreen()),
    ));
    await tester.pumpAndSettle();

    expect(find.text('Diesel'), findsOneWidget);
    expect(find.text('₹500.00'), findsOneWidget);
    expect(find.text('New entry'), findsNothing);
  });
}
