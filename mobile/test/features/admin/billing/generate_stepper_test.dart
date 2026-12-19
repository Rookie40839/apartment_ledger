import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/generate_bills_screen.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Settings extends Fake implements SettingsRepository {
  _Settings(this.configured);
  final bool configured;
  @override
  Future<PaymentDetails> paymentDetails() async => PaymentDetails(configured: configured);
}

class _Repo extends Fake implements BillingRepository {
  _Repo({this.pastDue = false});
  final bool pastDue;
  final calls = <(String, String?)>[];
  final confirmed = <bool>[];
  @override
  Future<GenerateResult> generate({required String billingMonth, String? description, bool confirmPastDue = false}) async {
    calls.add((billingMonth, description));
    confirmed.add(confirmPastDue);
    if (pastDue && !confirmPastDue) throw const ApiError('The due date has already passed.', code: ApiError.billsPastDue);
    return const GenerateResult(created: 118, skippedExisting: 2);
  }
}

void main() {
  test('two months back to the next one', () {
    expect(billableMonths(DateTime(2026, 12, 17)), [for (final m in [13, 12, 11, 10]) DateTime(2026, m)]);
  });

  for (final anyway in [true, false]) {
    testWidgets('past-due bills are made only after a confirmation (${anyway ? 'given' : 'refused'})', (tester) async {
      tester.view.physicalSize = const Size(800, 1600);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final repo = _Repo(pastDue: true);
      await tester.pumpWidget(ProviderScope(
        overrides: [
          billingRepositoryProvider.overrideWithValue(repo),
          settingsRepositoryProvider.overrideWithValue(_Settings(true)),
          sessionOverride(AppRole.admin),
        ],
        child: const MaterialApp(home: GenerateBillsScreen()),
      ));
      await tester.pumpAndSettle();
      for (var i = 0; i < 2; i++) {
        await tester.tap(find.text('Next').hitTestable());
        await tester.pumpAndSettle();
      }
      await tester.tap(find.text('Generate').hitTestable());
      await tester.pumpAndSettle();
      expect(find.text('The due date has already passed.'), findsOneWidget);
      await tester.tap(find.text(anyway ? 'Make them anyway' : 'Cancel'));
      await tester.pumpAndSettle();
      expect(repo.confirmed, anyway ? [false, true] : [false]);
      expect(find.textContaining('Created 118 bills'), anyway ? findsOneWidget : findsNothing);
    });
  }

  testWidgets('three steps: month, note, review; Generate sends what was chosen', (tester) async {
    tester.view.physicalSize = const Size(800, 1600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final repo = _Repo();
    await tester.pumpWidget(ProviderScope(
      overrides: [
        billingRepositoryProvider.overrideWithValue(repo),
        settingsRepositoryProvider.overrideWithValue(_Settings(true)),
        sessionOverride(AppRole.admin),
      ],
      child: const MaterialApp(home: GenerateBillsScreen()),
    ));
    await tester.pumpAndSettle();

    expect(find.text('Step 1 of 3'), findsOneWidget);
    expect(find.text('Select month'), findsOneWidget);
    expect(find.text('Generate').hitTestable(), findsNothing); // only on the last step

    await tester.tap(find.text('Next').hitTestable());
    await tester.pumpAndSettle();
    expect(find.text('Step 2 of 3'), findsOneWidget);
    await tester.enterText(find.byType(TextField), 'Includes water charges');
    await tester.tap(find.text('Next').hitTestable());
    await tester.pumpAndSettle();
    expect(find.text('Review and generate'), findsOneWidget);
    expect(find.text('Note: Includes water charges'), findsOneWidget);

    await tester.tap(find.text('Generate').hitTestable());
    await tester.pumpAndSettle();
    final now = DateTime.now();
    expect(repo.calls, [(DateFormat('yyyy-MM-dd').format(DateTime(now.year, now.month, 1)), 'Includes water charges')]);
    expect(find.text('Created 118 bills. Skipped 2 that already existed.'), findsOneWidget);
  });

  for (final role in [AppRole.admin, AppRole.accountant]) {
    testWidgets('without payment details Generate is disabled (${role.name})', (tester) async {
      tester.view.physicalSize = const Size(800, 1600);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final repo = _Repo();
      final router = GoRouter(routes: [
        GoRoute(path: '/', builder: (_, __) => const GenerateBillsScreen()),
        GoRoute(path: '/admin/more/payment-details', builder: (_, __) => const Text('PAYMENT DETAILS')),
      ]);
      addTearDown(router.dispose);
      await tester.pumpWidget(ProviderScope(
        overrides: [
          billingRepositoryProvider.overrideWithValue(repo),
          settingsRepositoryProvider.overrideWithValue(_Settings(false)),
          sessionOverride(role),
        ],
        child: MaterialApp.router(routerConfig: router),
      ));
      await tester.pumpAndSettle();
      for (var i = 0; i < 2; i++) {
        await tester.tap(find.text('Next').hitTestable());
        await tester.pumpAndSettle();
      }
      await tester.tap(find.text('Generate').hitTestable());
      await tester.pumpAndSettle();
      expect(repo.calls, isEmpty);

      // Only a society admin can save payment details, so only they get the way there.
      await tester.tap(find.text('Add payment details first'));
      await tester.pumpAndSettle();
      expect(find.text('PAYMENT DETAILS'), role == AppRole.admin ? findsOneWidget : findsNothing);
    });
  }
}
