import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/dues_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements DuesRepository {
  _Repo(this.credit);
  final int credit;
  @override
  Future<List<Bill>> bills() async => const [];
  @override
  Future<int> advanceBalance() async => credit;
}

Future<void> _open(WidgetTester tester, int credit) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [duesRepositoryProvider.overrideWithValue(_Repo(credit))],
    child: const MaterialApp(home: DuesScreen()),
  ));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('a flat with credit sees it above its bills', (tester) async {
    await _open(tester, 125000);
    expect(find.text('Credit ₹1,250.00'), findsOneWidget);
    expect(find.text('No bills yet.'), findsOneWidget);
  });

  testWidgets('no credit, no card', (tester) async {
    await _open(tester, 0);
    expect(find.byType(AdvanceCreditCard), findsNothing);
  });
}
