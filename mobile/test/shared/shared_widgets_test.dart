import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/account/profile_repository.dart';
import 'package:apartment_ledger/features/notifications/notifications_repository.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:apartment_ledger/shared/app_top_bar.dart';
import 'package:apartment_ledger/shared/filter_chips.dart';
import 'package:apartment_ledger/shared/segmented_tabs.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../helpers/session_override.dart';

class _Profile implements ProfileRepository {
  _Profile(this.p);
  final Profile p;
  @override
  Future<Profile> me() async => p;
}

void main() {
  test('role pill: the apt code for residents, the role for staff', () {
    expect(rolePillText(AppRole.resident, 'GRE000042'), 'GRE000042');
    expect(rolePillText(AppRole.resident, null), 'RESIDENT');
    expect(rolePillText(AppRole.admin, 'ignored'), 'ADMIN');
    expect(rolePillText(AppRole.superAdmin, null), 'SUPER ADMIN');
    expect(rolePillText(AppRole.accountant, null), 'ACCOUNTANT');
    expect(rolePillText(AppRole.auditor, null), 'AUDITOR');
    expect(rolePillText(null, null), '');
  });

  test('AmountText splits the Indian-grouped amount and hides zero paise', () {
    expect(AmountText.parts(1234567800), (sign: '', rupees: '1,23,45,678', paise: ''));
    expect(AmountText.parts(150050), (sign: '', rupees: '1,500', paise: '.50'));
    expect(AmountText.parts(-250000), (sign: '-', rupees: '2,500', paise: ''));
    expect(AmountText.parts(500000, alwaysShowPaise: true), (sign: '', rupees: '5,000', paise: '.00'));
    expect(AmountText.parts(0), (sign: '', rupees: '0', paise: ''));
  });

  testWidgets('AmountText reads out the full amount', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: AmountText(150000))));
    expect(find.bySemanticsLabel('₹1,500.00'), findsOneWidget);
  });

  testWidgets('SegmentedTabs and FilterChips report the tapped value', (tester) async {
    int? tab;
    String? chip;
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: Column(children: [
          SegmentedTabs<int>(segments: const [(0, 'Flats'), (1, 'Residents')], selected: 0, onChanged: (v) => tab = v),
          FilterChips<String>(options: const [('ALL', 'All'), ('PAID', 'Paid')], selected: 'ALL', onSelected: (v) => chip = v),
        ]),
      ),
    ));
    await tester.tap(find.text('Residents'));
    await tester.tap(find.text('Paid'));
    expect(tab, 1);
    expect(chip, 'PAID');
  });

  testWidgets('the shell top bar shows the apt code and initials, and opens Profile and Notifications', (tester) async {
    final router = GoRouter(initialLocation: '/resident', routes: [
      GoRoute(
        path: '/resident',
        builder: (_, __) => const Scaffold(appBar: AppTopBar(home: '/resident'), body: Text('HOME')),
        routes: [
          GoRoute(path: 'profile', builder: (_, __) => const Text('PROFILE SCREEN')),
          // DS3: residents have an Alerts tab, so the bell switches to it.
          GoRoute(path: 'alerts', builder: (_, __) => const Text('NOTIFICATIONS SCREEN')),
        ],
      ),
    ]);
    addTearDown(router.dispose);
    await tester.pumpWidget(ProviderScope(
      overrides: [
        sessionOverride(AppRole.resident),
        profileRepositoryProvider.overrideWithValue(_Profile(const Profile(
            role: 'RESIDENT', fullName: 'Priya Rao', email: 'p@x.com', aptCode: 'GRE000042'))),
        unreadCountProvider.overrideWith((ref) async => 3),
      ],
      child: MaterialApp.router(routerConfig: router),
    ));
    await tester.pumpAndSettle();
    expect(find.text('GRE000042'), findsOneWidget);
    expect(find.text('PR'), findsOneWidget);
    expect(find.text('3'), findsOneWidget);

    await tester.tap(find.byTooltip('Profile'));
    await tester.pumpAndSettle();
    expect(find.text('PROFILE SCREEN'), findsOneWidget);

    router.go('/resident');
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Notifications'));
    await tester.pumpAndSettle();
    expect(find.text('NOTIFICATIONS SCREEN'), findsOneWidget);
  });

  testWidgets('DS3: for staff the bell still opens notifications over Home', (tester) async {
    final router = GoRouter(initialLocation: '/admin', routes: [
      GoRoute(
        path: '/admin',
        builder: (_, __) => const Scaffold(appBar: AppTopBar(home: '/admin'), body: Text('HOME')),
        routes: [GoRoute(path: 'notifications', builder: (_, __) => const Text('STAFF NOTIFICATIONS'))],
      ),
    ]);
    addTearDown(router.dispose);
    await tester.pumpWidget(ProviderScope(
      overrides: [
        sessionOverride(AppRole.admin),
        profileRepositoryProvider.overrideWithValue(
            _Profile(const Profile(role: 'ADMIN', fullName: 'Vikram Shah', email: 'v@x.com'))),
        unreadCountProvider.overrideWith((ref) async => 0),
      ],
      child: MaterialApp.router(routerConfig: router),
    ));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Notifications'));
    await tester.pumpAndSettle();
    expect(find.text('STAFF NOTIFICATIONS'), findsOneWidget);
  });
}
