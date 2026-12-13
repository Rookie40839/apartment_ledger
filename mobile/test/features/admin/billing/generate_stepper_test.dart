import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/generate_bills_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements BillingRepository {
  final calls = <(String, String?)>[];
  @override
  Future<GenerateResult> generate({required String billingMonth, String? description}) async {
    calls.add((billingMonth, description));
    return const GenerateResult(created: 118, skippedExisting: 2);
  }
}

void main() {
  testWidgets('three steps: month, note, review; Generate sends what was chosen', (tester) async {
    tester.view.physicalSize = const Size(800, 1600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final repo = _Repo();
    await tester.pumpWidget(ProviderScope(
      overrides: [billingRepositoryProvider.overrideWithValue(repo)],
      child: const MaterialApp(home: GenerateBillsScreen()),
    ));
    await tester.pumpAndSettle();

    expect(find.text('Month'), findsOneWidget);
    expect(find.text('Details'), findsOneWidget);
    expect(find.text('Review and generate'), findsOneWidget);
    expect(find.text('Generate').hitTestable(), findsNothing); // only on the last step

    await tester.tap(find.text('Next').hitTestable());
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, 'Note on the bill (optional)'), 'Includes water charges');
    await tester.tap(find.text('Next').hitTestable());
    await tester.pumpAndSettle();
    expect(find.text('Note: Includes water charges'), findsOneWidget);

    await tester.tap(find.text('Generate').hitTestable());
    await tester.pumpAndSettle();
    final now = DateTime.now();
    expect(repo.calls, [(DateFormat('yyyy-MM-dd').format(DateTime(now.year, now.month, 1)), 'Includes water charges')]);
    expect(find.text('Created 118 bills. Skipped 2 that already existed.'), findsOneWidget);
  });
}
