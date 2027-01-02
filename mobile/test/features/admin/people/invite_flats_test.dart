import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/admin/people/invites_screen.dart';
import 'package:apartment_ledger/features/admin/people/people_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

Future<void> _open(WidgetTester tester, Future<List<Flat>> Function() flats) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [flatsProvider.overrideWith((ref) => flats())],
    child: MaterialApp(
      home: Consumer(
        builder: (context, ref, _) =>
            TextButton(onPressed: () => showCreateInvite(context, ref), child: const Text('open')),
      ),
    ),
  ));
  await tester.tap(find.text('open'));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('no flats yet: the invite form says so', (tester) async {
    await _open(tester, () async => const []);
    expect(find.textContaining('No flats have been added yet'), findsOneWidget);
  });

  testWidgets('flats that failed to load can be loaded again', (tester) async {
    var calls = 0;
    await _open(tester, () async {
      calls++;
      throw const ApiError('offline');
    });
    await tester.tap(find.textContaining('did not load'));
    await tester.pumpAndSettle();
    expect(calls, 2);
  });
}
