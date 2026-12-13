import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/features/auth/account_status_screen.dart';
import 'package:apartment_ledger/features/auth/login_screen.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/fake_adapter.dart';
import '../../helpers/fake_auth_repository.dart';

Future<FakeAuthRepository> _login(WidgetTester tester, ApiError failure) async {
  final repo = FakeAuthRepository()..failWith = failure;
  final router = GoRouter(initialLocation: '/login', routes: [
    GoRoute(path: '/login', builder: (_, __) => const LoginScreen()),
    GoRoute(path: '/forgot', builder: (_, __) => const SizedBox()),
    GoRoute(path: '/register/invite', builder: (_, __) => const SizedBox()),
    GoRoute(path: '/register/society', builder: (_, __) => const SizedBox()),
    GoRoute(path: '/account-status', builder: (_, s) => AccountStatusScreen(code: s.uri.queryParameters['code'])),
  ]);
  addTearDown(router.dispose);
  await tester.pumpWidget(ProviderScope(
    overrides: [tokenStoreProvider.overrideWithValue(MemoryTokenStore()), authRepositoryProvider.overrideWithValue(repo)],
    child: MaterialApp.router(routerConfig: router),
  ));
  await tester.pumpAndSettle();
  await tester.enterText(find.widgetWithText(TextField, 'Email').first, 'a@b.com');
  await tester.enterText(find.widgetWithText(TextField, 'Password').first, 'Password123');
  // DS3: the welcome header is taller, so the button may start below a small test screen.
  await tester.ensureVisible(find.widgetWithText(FilledButton, 'Log in'));
  await tester.pumpAndSettle();
  await tester.tap(find.widgetWithText(FilledButton, 'Log in'));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('a pending account is sent to the waiting screen instead of an error line', (tester) async {
    await _login(tester, const ApiError('Your registration is waiting for approval', status: 403, code: ApiError.accountPendingApproval));
    expect(find.text('Waiting for approval'), findsWidgets);
    expect(find.text('Back to login'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, 'Log in'), findsNothing);
  });

  testWidgets('a rejected account is sent to the rejected screen', (tester) async {
    await _login(tester, const ApiError('Your registration was not approved', status: 403, code: ApiError.accountRejected));
    expect(find.text('Registration rejected'), findsWidgets);
    expect(find.textContaining('reason was emailed'), findsOneWidget);
    await tester.tap(find.text('Back to login'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(FilledButton, 'Log in'), findsOneWidget);
  });

  testWidgets('any other 403 stays on the login screen with the message', (tester) async {
    await _login(tester, const ApiError('Account is inactive', status: 403));
    expect(find.text('Account is inactive'), findsOneWidget);
    expect(find.text('Waiting for approval'), findsNothing);
  });

  test('only the two approval codes have a status screen', () {
    expect(accountStatusLocation(const ApiError('x', code: ApiError.accountPendingApproval)),
        '/account-status?code=ACCOUNT_PENDING_APPROVAL');
    expect(accountStatusLocation(const ApiError('x', code: 'SOMETHING_ELSE')), isNull);
    expect(accountStatusLocation(const ApiError('x')), isNull);
  });
}
