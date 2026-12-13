import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/dues_screen.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

Bill _bill(String id, String month, int total, int paid, String status, String due) => Bill(
    id: id, billingMonth: month, baseAmountPaise: total, lateFeePaise: 0, totalPaise: total,
    amountPaidPaise: paid, status: status, dueDate: due);

final _today = DateTime(2026, 12, 13);
final _paid = _bill('p', '2026-09-01', 350000, 350000, 'PAID', '2026-09-10');
final _overdueByDate = _bill('o1', '2026-11-01', 350000, 190000, 'PARTIALLY_PAID', '2026-11-10');
final _overdueMarked = _bill('o2', '2026-10-01', 350000, 0, 'OVERDUE', '2026-10-10');
final _pending = _bill('n', '2026-12-01', 360000, 0, 'PENDING', '2026-12-20');
final _void = _bill('v', '2026-08-01', 350000, 0, 'VOID', '2026-08-10');
final _all = [_pending, _overdueByDate, _overdueMarked, _paid, _void];

class _Repo extends Fake implements DuesRepository {
  @override
  Future<List<Bill>> bills() async => _all;
  @override
  Future<int> advanceBalance() async => 0;
}

void main() {
  group('duesFilterMatches', () {
    List<String> ids(DuesFilter f) => [for (final b in _all) if (duesFilterMatches(b, f, _today)) b.id];

    test('All shows everything, including void bills', () => expect(ids(DuesFilter.all), ['n', 'o1', 'o2', 'p', 'v']));
    test('Paid shows paid bills only', () => expect(ids(DuesFilter.paid), ['p']));
    test('Overdue: unpaid past the due date, or marked overdue', () => expect(ids(DuesFilter.overdue), ['o1', 'o2']));
    test('Pending: unpaid and not yet due', () => expect(ids(DuesFilter.pending), ['n']));

    test('the due date itself is not overdue yet', () {
      final dueToday = _bill('t', '2026-12-01', 1000, 0, 'PENDING', '2026-12-13');
      expect(duesFilterMatches(dueToday, DuesFilter.overdue, DateTime(2026, 12, 13, 23, 59)), isFalse);
      expect(duesFilterMatches(dueToday, DuesFilter.pending, DateTime(2026, 12, 13, 23, 59)), isTrue);
    });
  });

  testWidgets('the month table filters with the chips and totals what is outstanding', (tester) async {
    tester.view.physicalSize = const Size(800, 2000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(ProviderScope(
      overrides: [duesRepositoryProvider.overrideWithValue(_Repo())],
      child: const MaterialApp(home: DuesScreen()),
    ));
    await tester.pumpAndSettle();

    // Outstanding = 1,60,000 + 3,50,000 + 3,60,000 paise (paid and void bills owe nothing).
    expect(find.byWidgetPredicate((w) => w is AmountText && w.paise == 870000), findsOneWidget);
    for (final m in ['December 2026', 'November 2026', 'October 2026', 'September 2026', 'August 2026']) {
      expect(find.text(m), findsOneWidget, reason: m);
    }

    await tester.tap(find.text('Paid').first);
    await tester.pumpAndSettle();
    expect(find.text('September 2026'), findsOneWidget);
    expect(find.text('December 2026'), findsNothing);

    await tester.tap(find.text('Overdue').first);
    await tester.pumpAndSettle();
    expect(find.text('November 2026'), findsOneWidget);
    expect(find.text('October 2026'), findsOneWidget);
    expect(find.text('September 2026'), findsNothing);
  });
}
