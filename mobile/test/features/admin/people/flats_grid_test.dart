import 'package:apartment_ledger/features/admin/people/flats_screen.dart';
import 'package:apartment_ledger/features/admin/people/people_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements PeopleRepository {
  _Repo(this.list);
  final List<Flat> list;
  @override
  Future<List<Flat>> flats() async => list;
}

Flat _f(String n, String? block, String status, {int residents = 0}) => Flat(
      id: '$block-$n',
      flatNumber: n,
      block: block,
      status: status,
      residents: [for (var i = 0; i < residents; i++) FlatResident(id: '$n$i', fullName: 'R$i', status: 'ACTIVE')],
    );

void main() {
  test('flats are grouped by block, blocks sorted with "No block" last, numbers in numeric order', () {
    final g = flatsByBlock([_f('10', 'B', 'VACANT'), _f('2', 'B', 'OCCUPIED'), _f('1', null, 'VACANT'), _f('101', 'A', 'PARTIAL')]);
    expect(g.keys, ['Block A', 'Block B', 'No block']);
    expect(g['Block B']!.map((f) => f.flatNumber), ['2', '10']);
  });

  test('each status has its own colour', () {
    final colours = {for (final s in ['OCCUPIED', 'PARTIAL', 'VACANT']) flatColors(s).$1};
    expect(colours.length, 3);
    expect(flatColors('UNKNOWN').$1, isNot(flatColors('OCCUPIED').$1));
  });

  testWidgets('the grid shows each block, a legend and a tile per flat', (tester) async {
    tester.view.physicalSize = const Size(800, 1600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(ProviderScope(
      overrides: [
        peopleRepositoryProvider.overrideWithValue(
            _Repo([_f('101', 'A', 'OCCUPIED', residents: 2), _f('102', 'A', 'VACANT'), _f('201', 'B', 'PARTIAL', residents: 1)])),
      ],
      child: const MaterialApp(home: FlatsScreen()),
    ));
    await tester.pumpAndSettle();
    expect(find.text('Flats & residents'), findsOneWidget);
    expect(find.text('Block A'), findsOneWidget);
    expect(find.text('Block B'), findsOneWidget);
    for (final l in ['Occupied', 'Partly occupied', 'Vacant']) {
      expect(find.text(l), findsWidgets, reason: l); // legend, and a count tile for two of them
    }
    expect(find.text('A-101'), findsOneWidget);
    expect(find.bySemanticsLabel('A-101, occupied, 2 residents'), findsOneWidget);
    expect(find.text('Add flat'), findsOneWidget);
  });

  testWidgets('no flats: a prompt to add the first one', (tester) async {
    await tester.pumpWidget(ProviderScope(
      overrides: [peopleRepositoryProvider.overrideWithValue(_Repo(const []))],
      child: const MaterialApp(home: FlatsScreen()),
    ));
    await tester.pumpAndSettle();
    expect(find.text('No flats yet. Add the first one.'), findsOneWidget);
  });
}
