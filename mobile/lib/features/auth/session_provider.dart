import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/jwt.dart';
import '../../core/providers.dart';
import '../../core/role.dart';
import '../../core/token_store.dart';
import 'auth_repository.dart';

final authRepositoryProvider =
    Provider<AuthRepository>((ref) => DioAuthRepository(ref.watch(apiClientProvider)));

class Session {
  const Session({required this.role, required this.userType, this.societyId, this.userId});
  final AppRole role;
  final String userType;
  final String? societyId;
  final String? userId;
}

final sessionProvider =
    AsyncNotifierProvider<SessionNotifier, Session?>(SessionNotifier.new);

/// Holds who is signed in. Methods that talk to the server throw [ApiError]
/// so the calling screen can show the message; they never leave the notifier in
/// an error state (that would bounce the router).
class SessionNotifier extends AsyncNotifier<Session?> {
  @override
  Future<Session?> build() async {
    ref.listen<int>(sessionExpiredProvider, (_, __) => state = const AsyncData(null));
    final store = ref.read(tokenStoreProvider);
    final tokens = await store.read();
    if (tokens == null) return null;
    final session = _toSession(tokens);
    if (session == null) await store.clear(); // role we do not know: start signed out
    return session;
  }

  static Session? _toSession(Tokens t) {
    final role = AppRole.parse(t.role);
    if (role == null) return null;
    return Session(role: role, userType: t.userType, societyId: t.societyId, userId: jwtSubject(t.access));
  }

  Future<void> login(String email, String password) async =>
      _start(await ref.read(authRepositoryProvider).login(email.trim(), password));

  Future<void> loginWithOtp(String identifier, String otp) async =>
      _start(await ref.read(authRepositoryProvider).otpLogin(identifier.trim(), otp.trim()));

  Future<void> sendOtp(String identifier, {String purpose = 'LOGIN'}) =>
      ref.read(authRepositoryProvider).sendOtp(identifier.trim(), purpose);

  Future<void> resetPassword(String email, String otp, String newPassword) =>
      ref.read(authRepositoryProvider).resetPassword(email.trim(), otp.trim(), newPassword);

  Future<void> _start(Tokens tokens) async {
    final session = _toSession(tokens);
    final store = ref.read(tokenStoreProvider);
    if (session == null) {
      await store.clear();
      throw const ApiError('This account type is not supported in the app yet. Please use the website.');
    }
    await store.save(tokens);
    state = AsyncData(session);
  }

  /// Signs out locally first, then tells the server on a best-effort basis.
  Future<void> logout() async {
    final store = ref.read(tokenStoreProvider);
    final tokens = await store.read();
    await store.clear();
    state = const AsyncData(null);
    if (tokens != null) {
      try {
        await ref.read(authRepositoryProvider).logout(tokens.refresh);
      } catch (_) {
        // The session is already gone on this phone; the refresh token expires on its own.
      }
    }
  }

  /// Deletes the account on the server, then clears this phone. If the server refuses
  /// (wrong password, last admin, payment in progress) the error is thrown and the user stays signed in.
  Future<void> deleteAccount(String password) async {
    await ref.read(authRepositoryProvider).deleteAccount(password);
    await ref.read(tokenStoreProvider).clear();
    state = const AsyncData(null);
  }
}
