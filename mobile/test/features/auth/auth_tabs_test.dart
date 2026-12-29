import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/features/auth/auth_tabs.dart';
import 'package:apartment_ledger/features/auth/login_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../helpers/fake_adapter.dart';
import '../../helpers/field_finder.dart';

Future<void> _open(WidgetTester tester) async {
  tester.view.physicalSize = const Size(360, 1100);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    key: UniqueKey(),
    overrides: [tokenStoreProvider.overrideWithValue(MemoryTokenStore())],
    child: const MaterialApp(home: LoginScreen()),
  ));
  await tester.pumpAndSettle();
}

AuthTab _selected(WidgetTester tester) => tester.widget<AuthTabs>(find.byType(AuthTabs)).selected;

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  testWidgets('Resident and Admin share the form and keep what was typed', (tester) async {
    await _open(tester);
    expect(_selected(tester), AuthTab.resident);
    await tester.enterText(fieldBelow('Email'), 'a@b.com');
    await tester.tap(find.text('Admin'));
    await tester.pumpAndSettle();
    expect(_selected(tester), AuthTab.admin);
    expect(find.text('a@b.com'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, 'Log in'), findsOneWidget);
  });

  testWidgets('Register society still lists the three ways to join', (tester) async {
    await _open(tester);
    await tester.tap(find.text('Register society'));
    await tester.pumpAndSettle();
    expect(find.text('Register your society'), findsOneWidget);
    expect(find.text('Join as an admin'), findsOneWidget);
    expect(find.text('Accept resident invite'), findsOneWidget);
  });

  testWidgets('the last sign-in tab used is selected next time', (tester) async {
    await _open(tester);
    await tester.tap(find.text('Admin'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Register society'));
    await tester.pumpAndSettle();
    await _open(tester);
    expect(_selected(tester), AuthTab.admin);
  });
}
