import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/core/token_store.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';

import '../../helpers/fake_adapter.dart';
import '../../helpers/fake_auth_repository.dart';

const _resident = Tokens(access: 'a', refresh: 'r', role: 'RESIDENT', userType: 'RESIDENT', societyId: 's1');
const _auditor = Tokens(access: 'a', refresh: 'r', role: 'AUDITOR', userType: 'STAFF', societyId: 's1');
const _unknown = Tokens(access: 'a', refresh: 'r', role: 'WEIRD', userType: 'X');

ProviderContainer _container(MemoryTokenStore store, FakeAuthRepository repo) {
  final c = ProviderContainer(overrides: [
    tokenStoreProvider.overrideWithValue(store),
    authRepositoryProvider.overrideWithValue(repo),
  ]);
  addTearDown(c.dispose);
  return c;
}

void main() {
  test('stored tokens restore the session on start', () async {
    final c = _container(MemoryTokenStore(_auditor), FakeAuthRepository());
    final s = await c.read(sessionProvider.future);
    expect(s!.role, AppRole.auditor);
    expect(s.societyId, 's1');
  });

  test('no stored tokens means signed out', () async {
    final c = _container(MemoryTokenStore(), FakeAuthRepository());
    expect(await c.read(sessionProvider.future), isNull);
  });

  test('stored tokens with an unknown role are discarded', () async {
    final store = MemoryTokenStore(_unknown);
    final c = _container(store, FakeAuthRepository());
    expect(await c.read(sessionProvider.future), isNull);
    expect(store.tokens, isNull);
  });

  test('login saves tokens and sets the session', () async {
    final store = MemoryTokenStore();
    final repo = FakeAuthRepository()..loginResult = _resident;
    final c = _container(store, repo);
    await c.read(sessionProvider.future);

    await c.read(sessionProvider.notifier).login(' a@b.com ', 'pw');

    expect(c.read(sessionProvider).value!.role, AppRole.resident);
    expect(store.tokens!.refresh, 'r');
  });

  test('unknown role at login throws, stays signed out and stores nothing', () async {
    final store = MemoryTokenStore();
    final repo = FakeAuthRepository()..loginResult = _unknown;
    final c = _container(store, repo);
    await c.read(sessionProvider.future);

    await expectLater(c.read(sessionProvider.notifier).login('a@b.com', 'pw'), throwsA(isA<ApiError>()));

    expect(c.read(sessionProvider).value, isNull);
    expect(c.read(sessionProvider).hasError, isFalse);
    expect(store.tokens, isNull);
  });

  test('a failed login throws the server message and keeps the state clean', () async {
    final repo = FakeAuthRepository()..failWith = const ApiError('Invalid credentials', status: 401);
    final c = _container(MemoryTokenStore(), repo);
    await c.read(sessionProvider.future);

    await expectLater(
      c.read(sessionProvider.notifier).login('a@b.com', 'bad'),
      throwsA(isA<ApiError>().having((e) => e.message, 'message', 'Invalid credentials')),
    );
    expect(c.read(sessionProvider).hasError, isFalse);
  });

  test('otp login works and send uses the requested purpose', () async {
    final repo = FakeAuthRepository()..otpResult = _resident;
    final c = _container(MemoryTokenStore(), repo);
    await c.read(sessionProvider.future);
    final n = c.read(sessionProvider.notifier);

    await n.sendOtp('a@b.com');
    await n.sendOtp('a@b.com', purpose: 'RESET_PASSWORD');
    await n.loginWithOtp('a@b.com', '123456');

    expect(repo.otpPurposes, ['LOGIN', 'RESET_PASSWORD']);
    expect(c.read(sessionProvider).value!.role, AppRole.resident);
  });

  test('logout signs out locally even when the server call fails', () async {
    final store = MemoryTokenStore(_resident);
    final repo = FakeAuthRepository()..logoutThrows = true;
    final c = _container(store, repo);
    await c.read(sessionProvider.future);

    await c.read(sessionProvider.notifier).logout();

    expect(c.read(sessionProvider).value, isNull);
    expect(store.tokens, isNull);
    expect(repo.loggedOut, ['r']);
  });

  test('a rejected refresh signs the user out', () async {
    final c = _container(MemoryTokenStore(_resident), FakeAuthRepository());
    await c.read(sessionProvider.future);

    c.read(sessionExpiredProvider.notifier).state++;
    await Future<void>.delayed(Duration.zero);

    expect(c.read(sessionProvider).value, isNull);
  });
}
