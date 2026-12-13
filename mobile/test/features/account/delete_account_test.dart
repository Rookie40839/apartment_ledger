import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/core/token_store.dart';
import 'package:apartment_ledger/features/account/delete_account_screen.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

import '../../helpers/fake_adapter.dart';
import '../../helpers/fake_auth_repository.dart';

const _resident = Tokens(access: 'a', refresh: 'r', role: 'RESIDENT', userType: 'RESIDENT', societyId: 's1');

ProviderContainer _container(MemoryTokenStore store, FakeAuthRepository repo) {
  final c = ProviderContainer(overrides: [
    tokenStoreProvider.overrideWithValue(store),
    authRepositoryProvider.overrideWithValue(repo),
  ]);
  addTearDown(c.dispose);
  return c;
}

void main() {
  group('canConfirmDeletion', () {
    test('needs the word and a password', () {
      expect(canConfirmDeletion(typedWord: 'DELETE', password: 'pw'), isTrue);
      expect(canConfirmDeletion(typedWord: 'DELETE', password: ''), isFalse);
      expect(canConfirmDeletion(typedWord: 'delet', password: 'pw'), isFalse);
      expect(canConfirmDeletion(typedWord: '', password: 'pw'), isFalse);
    });
    test('ignores case and surrounding spaces', () {
      expect(canConfirmDeletion(typedWord: ' delete ', password: 'pw'), isTrue);
    });
  });

  group('SessionNotifier.deleteAccount', () {
    test('success sends the password, clears the stored tokens and signs out', () async {
      final store = MemoryTokenStore(_resident);
      final repo = FakeAuthRepository();
      final c = _container(store, repo);
      expect(await c.read(sessionProvider.future), isNotNull);

      await c.read(sessionProvider.notifier).deleteAccount('secret');

      expect(repo.deletedWith, ['secret']);
      expect(store.tokens, isNull);
      expect(c.read(sessionProvider).value, isNull);
    });

    test('a server refusal keeps the user signed in and surfaces the message', () async {
      final store = MemoryTokenStore(_resident);
      final repo = FakeAuthRepository()..failWith = const ApiError('You are the last admin of this society.');
      final c = _container(store, repo);
      await c.read(sessionProvider.future);

      await expectLater(
        c.read(sessionProvider.notifier).deleteAccount('secret'),
        throwsA(isA<ApiError>().having((e) => e.message, 'message', contains('last admin'))),
      );

      expect(store.tokens, isNotNull);
      expect(c.read(sessionProvider).value, isNotNull);
    });
  });
}
