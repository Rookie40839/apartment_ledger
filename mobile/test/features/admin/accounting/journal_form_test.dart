import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/journal_screen.dart';
import 'package:apartment_ledger/features/admin/people/people_repository.dart';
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
    String? flatId,
  }) async {
    posted.add({
      'debit': debitAccount,
      'credit': creditAccount,
      'paise': amountPaise,
      'description': description,
      'flatId': flatId,
    });
  }
}

const _flats = [
  Flat(id: 'f1', flatNumber: '101', status: 'OCCUPIED', residents: [], block: 'A'),
  Flat(id: 'f2', flatNumber: '102', status: 'VACANT', residents: []),
];

Future<_Repo> _openForm(WidgetTester tester) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [
      sessionOverride(AppRole.accountant),
      accountingRepositoryProvider.overrideWithValue(repo),
      flatsProvider.overrideWith((ref) async => _flats),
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
      expect(repo.posted.single['flatId'], isNull);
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

  testWidgets('the flat picker appears only for receivable or advance, and is required there', (tester) async {
    final repo = await _openForm(tester);
    expect(find.byKey(const ValueKey('Flat')), findsNothing);

    await _pick(tester, 'Debit account', 'Accounts receivable (flat dues)');
    await _pick(tester, 'Credit account', 'Manual adjustment');
    expect(find.byKey(const ValueKey('Flat')), findsOneWidget);

    await tester.enterText(find.widgetWithText(TextField, 'Amount (₹)'), '200');
    await tester.enterText(find.widgetWithText(TextField, 'Description'), 'Repair recharge');
    await _submit(tester);
    expect(find.text('Choose the flat this entry is for.'), findsOneWidget);

    await _pick(tester, 'Flat', 'A-101');
    await _submit(tester);
    expect(find.text('Flat  A-101'), findsOneWidget);
    await tester.tap(find.text('Post'));
    await tester.pumpAndSettle();

    expect(repo.posted.single['flatId'], 'f1');
    expect(repo.posted.single['paise'], 20000);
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
