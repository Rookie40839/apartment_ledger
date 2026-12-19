import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/settings/billing_settings_screen.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Settings extends Fake implements SettingsRepository {
  @override
  Future<BillingSettings> billingSettings() async =>
      const BillingSettings(id: 'b1', maintenancePaise: 250000, dueDay: 10, lateFeeType: 'FLAT', lateFeeValue: 20000);
}

class _Accounting extends Fake implements AccountingRepository {
  _Accounting(this.list);
  final List<LateFeeWaiver> list;
  @override
  Future<List<LateFeeWaiver>> lateFeeWaivers() async => list;
}

Future<void> _openLog(WidgetTester tester, List<LateFeeWaiver> list) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [
      sessionOverride(AppRole.auditor),
      settingsRepositoryProvider.overrideWithValue(_Settings()),
      accountingRepositoryProvider.overrideWithValue(_Accounting(list)),
    ],
    child: const MaterialApp(home: BillingSettingsScreen()),
  ));
  tester.view.physicalSize = const Size(800, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpAndSettle();
  expect(find.text('Waiver log'), findsOneWidget);
}

void main() {
  test('parses a waiver row', () {
    final w = LateFeeWaiver.fromJson({
      'id': 'w1', 'billId': 'b1', 'aptCode': 'A-101', 'waivedAmountPaise': 5000, 'reason': 'first time',
      'createdAt': '2026-12-02T10:00:00Z',
    });
    expect(w.amountPaise, 5000);
    expect(w.aptCode, 'A-101');
    expect(w.createdAt.toUtc(), DateTime.utc(2026, 12, 2, 10));
  });

  testWidgets('the log lists each waiver with flat, reason and amount', (tester) async {
    await _openLog(tester, [
      LateFeeWaiver(id: 'w1', amountPaise: 5000, reason: 'first time', aptCode: 'A-101', createdAt: DateTime(2026, 12, 2)),
    ]);
    expect(find.text('A-101'), findsOneWidget);
    expect(find.text('2 Dec 2026'), findsOneWidget);
    expect(find.text('first time'), findsOneWidget);
  });

  testWidgets('empty log says so', (tester) async {
    await _openLog(tester, const []);
    expect(find.text('No late fees have been waived.'), findsOneWidget);
  });
}
