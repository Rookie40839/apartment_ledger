import 'package:apartment_ledger/features/admin/people/flats_screen.dart';
import 'package:apartment_ledger/features/admin/people/people_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements PeopleRepository {
  _Repo(this.changes);
  List<FlatBilling> changes;
  final saved = <(String, int, String)>[];
  final cleared = <String>[];
  final cancelled = <String>[];

  @override
  Future<List<FlatBilling>> flatBilling(String flatId) async => changes;

  @override
  Future<void> setFlatBilling(String flatId, {required int customAmountPaise, required String effectiveFrom}) async {
    saved.add((flatId, customAmountPaise, effectiveFrom));
    changes = [...changes, FlatBilling(customAmountPaise: customAmountPaise, effectiveFrom: effectiveFrom)];
  }

  @override
  Future<void> clearFlatBilling(String flatId, {required String from}) async {
    cleared.add(from);
    changes = [...changes, FlatBilling(customAmountPaise: null, effectiveFrom: from)];
  }

  @override
  Future<void> cancelFlatBilling(String flatId, String effectiveFrom) async {
    cancelled.add(effectiveFrom);
    changes = [for (final c in changes) if (c.effectiveFrom != effectiveFrom) c];
  }
}

Future<_Repo> _open(WidgetTester tester, List<FlatBilling> current) async {
  final repo = _Repo(current);
  await tester.pumpWidget(ProviderScope(
    overrides: [peopleRepositoryProvider.overrideWithValue(repo)],
    child: MaterialApp(home: Scaffold(body: ListView(children: const [FlatBillingSection(flatId: 'f1')]))),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  test('firstOfMonth always gives the 1st, zero-padded', () {
    expect(firstOfMonth(DateTime(2027, 3, 17)), '2027-03-01');
    expect(firstOfMonth(DateTime(2026, 12, 31)), '2026-12-01');
  });

  testWidgets('a flat on the default says so and has nothing to remove', (tester) async {
    await _open(tester, const []);
    expect(find.textContaining('Uses the society default'), findsOneWidget);
    expect(find.text('Use default'), findsNothing);
  });

  testWidgets('rupees are saved as paise from the first of the chosen month', (tester) async {
    final repo = await _open(tester, const []);
    await tester.enterText(find.byKey(const ValueKey('flat-amount')), '3250.75');
    await tester.tap(find.text('Save amount'));
    await tester.pumpAndSettle();

    final now = DateTime.now();
    expect(repo.saved.single, ('f1', 325075, firstOfMonth(DateTime(now.year, now.month))));
  });

  testWidgets('bad amounts are refused and never sent', (tester) async {
    final repo = await _open(tester, const []);
    for (final bad in ['', '0', '-10', '12.345', 'abc']) {
      await tester.enterText(find.byKey(const ValueKey('flat-amount')), bad);
      await tester.tap(find.text('Save amount'));
      await tester.pumpAndSettle();
      expect(find.textContaining('greater than zero'), findsOneWidget, reason: bad);
    }
    expect(repo.saved, isEmpty);
  });

  testWidgets('the schedule is shown; the amount can be ended and an upcoming change cancelled', (tester) async {
    final repo = await _open(tester, const [
      FlatBilling(customAmountPaise: 300000, effectiveFrom: '2026-04-01'),
      FlatBilling(customAmountPaise: 350000, effectiveFrom: '2030-07-01', upcoming: true),
    ]);
    expect(find.textContaining('its own amount, ₹3,000.00'), findsOneWidget);
    expect(find.text('₹3,500.00'), findsOneWidget);

    await tester.tap(find.text('Cancel change')); // only the upcoming one has it
    await tester.pumpAndSettle();
    expect(repo.cancelled, ['2030-07-01']);
    expect(find.text('₹3,500.00'), findsNothing);

    await tester.tap(find.text('Use default'));
    await tester.pumpAndSettle();
    final now = DateTime.now();
    expect(repo.cleared, [firstOfMonth(DateTime(now.year, now.month))]);
    expect(find.textContaining('Uses the society default'), findsOneWidget);
  });
}
