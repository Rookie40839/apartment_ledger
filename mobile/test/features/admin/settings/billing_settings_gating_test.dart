import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/settings/billing_settings_screen.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements SettingsRepository {
  final saved = <BillingSettings>[];
  String? message;

  @override
  Future<BillingSettings> billingSettings() async =>
      const BillingSettings(id: 'b1', maintenancePaise: 250000, dueDay: 10, lateFeeType: 'FLAT', lateFeeValue: 20000);

  @override
  Future<BillingSettings> saveBillingSettings(BillingSettings settings) async {
    saved.add(settings);
    return BillingSettings.fromJson({...settings.toJson(), 'id': 'b1', 'lateFeeEffectiveFrom': '2026-12-17', 'message': message});
  }
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [
      sessionOverride(role),
      settingsRepositoryProvider.overrideWithValue(repo),
      lateFeeWaiversProvider.overrideWith((ref) async => const <LateFeeWaiver>[]),
    ],
    child: const MaterialApp(home: BillingSettingsScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('auditor sees the settings but no Save and no inputs', (tester) async {
    await _open(tester, AppRole.auditor);
    expect(find.text('₹2,500.00'), findsOneWidget);
    expect(find.text('Day 10 of each month'), findsOneWidget);
    expect(find.text('₹200.00'), findsOneWidget);
    expect(find.text('Save settings'), findsNothing);
    expect(find.byType(TextField), findsNothing);
  });

  for (final role in [AppRole.admin, AppRole.superAdmin, AppRole.accountant]) {
    testWidgets('${role.name} can edit and save (server allows it)', (tester) async {
      await _open(tester, role);
      expect(find.text('Save settings'), findsOneWidget);
      expect(find.widgetWithText(TextField, '2500.00'), findsOneWidget);
    });
  }

  testWidgets('invalid input shows the error and is never sent', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    await tester.enterText(find.widgetWithText(TextField, '10'), '31');
    await tester.ensureVisible(find.text('Save settings'));
    await tester.tap(find.text('Save settings'));
    await tester.pump();
    expect(find.text('The due day must be a whole number from 1 to 28.'), findsOneWidget);
    expect(repo.saved, isEmpty);
  });

  testWidgets('valid input is sent in paise', (tester) async {
    final repo = await _open(tester, AppRole.accountant);
    await tester.enterText(find.widgetWithText(TextField, '2500.00'), '3000.5');
    await tester.ensureVisible(find.text('Save settings'));
    await tester.tap(find.text('Save settings'));
    await tester.pumpAndSettle();
    expect(repo.saved.single.maintenancePaise, 300050);
    expect(repo.saved.single.lateFeeValue, 20000);
    expect(find.text('Settings saved.'), findsOneWidget);
  });

  testWidgets('what the server decided about the start date is shown', (tester) async {
    final repo = await _open(tester, AppRole.admin)..message = 'Late fees start today, 17 Dec 2026.';
    await tester.ensureVisible(find.text('Save settings'));
    await tester.tap(find.text('Save settings'));
    await tester.pumpAndSettle();
    expect(find.text('Settings saved. Late fees start today, 17 Dec 2026.'), findsOneWidget);
    expect(find.text('17 Dec 2026'), findsOneWidget);
    expect(repo.saved, hasLength(1));
  });
}
