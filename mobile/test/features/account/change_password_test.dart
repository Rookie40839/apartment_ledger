import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/core/token_store.dart';
import 'package:apartment_ledger/features/account/change_password_screen.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/fake_adapter.dart';
import '../../helpers/fake_auth_repository.dart';

const _old = Tokens(access: 'a1', refresh: 'r1', role: 'ADMIN', userType: 'ADMIN', societyId: 's1');
const _fresh = Tokens(access: 'a2', refresh: 'r2', role: 'ADMIN', userType: 'ADMIN', societyId: 's1');

Future<(MemoryTokenStore, FakeAuthRepository, ProviderContainer)> _open(WidgetTester tester) async {
  final store = MemoryTokenStore(_old);
  final repo = FakeAuthRepository()..changePasswordResult = _fresh;
  final container = ProviderContainer(overrides: [
    tokenStoreProvider.overrideWithValue(store),
    authRepositoryProvider.overrideWithValue(repo),
  ]);
  addTearDown(container.dispose);
  await tester.pumpWidget(UncontrolledProviderScope(
    container: container,
    child: const MaterialApp(home: ChangePasswordScreen()),
  ));
  await container.read(sessionProvider.future);
  await tester.pumpAndSettle();
  return (store, repo, container);
}

Future<void> _fill(WidgetTester tester, String current, String next, String confirm) async {
  await tester.enterText(find.widgetWithText(TextField, 'Current password'), current);
  await tester.enterText(find.widgetWithText(TextField, 'New password'), next);
  await tester.enterText(find.widgetWithText(TextField, 'Repeat new password'), confirm);
  await tester.tap(find.widgetWithText(FilledButton, 'Change password'));
  await tester.pumpAndSettle();
}

void main() {
  group('changePasswordError', () {
    test('accepts a good change', () {
      expect(changePasswordError(current: 'old-pass', next: 'new-pass-1', confirm: 'new-pass-1'), isNull);
    });
    test('refuses short, mismatched, unchanged or missing input', () {
      expect(changePasswordError(current: '', next: 'new-pass-1', confirm: 'new-pass-1'), isNotNull);
      expect(changePasswordError(current: 'old-pass', next: 'short', confirm: 'short'), contains('at least 8'));
      expect(changePasswordError(current: 'old-pass', next: 'new-pass-1', confirm: 'new-pass-2'), contains('do not match'));
      expect(changePasswordError(current: 'same-pass', next: 'same-pass', confirm: 'same-pass'), contains('different'));
    });
  });

  testWidgets('success sends both passwords, stores the fresh tokens and stays signed in', (tester) async {
    final (store, repo, container) = await _open(tester);

    await _fill(tester, 'old-pass', 'new-pass-1', 'new-pass-1');

    expect(repo.passwordChanges, [('old-pass', 'new-pass-1')]);
    expect(store.tokens?.access, 'a2');
    expect(store.tokens?.refresh, 'r2');
    expect(container.read(sessionProvider).value, isNotNull);
    expect(find.text('Password changed. Your other devices have been signed out.'), findsOneWidget);
  });

  testWidgets('a mismatch is shown and nothing is sent', (tester) async {
    final (store, repo, _) = await _open(tester);

    await _fill(tester, 'old-pass', 'new-pass-1', 'new-pass-x');

    expect(find.text('The new passwords do not match.'), findsOneWidget);
    expect(repo.passwordChanges, isEmpty);
    expect(store.tokens?.access, 'a1');
  });

  testWidgets('a wrong current password keeps the old session and shows the server message', (tester) async {
    final (store, repo, container) = await _open(tester);
    repo.failWith = const ApiError('Current password is incorrect');

    await _fill(tester, 'wrong-pass', 'new-pass-1', 'new-pass-1');

    expect(find.text('Current password is incorrect'), findsOneWidget);
    expect(store.tokens?.access, 'a1');
    expect(container.read(sessionProvider).value, isNotNull);
  });
}
