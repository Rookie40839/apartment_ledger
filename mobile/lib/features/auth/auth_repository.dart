import 'package:dio/dio.dart';

import '../../core/api_client.dart';
import '../../core/api_error.dart';
import '../../core/token_store.dart';

/// Everything the auth screens ask of the backend. Failures surface as [ApiError].
abstract class AuthRepository {
  Future<Tokens> login(String email, String password);
  Future<void> sendOtp(String identifier, String purpose);
  Future<Tokens> otpLogin(String identifier, String otp);
  Future<void> resetPassword(String email, String otp, String newPassword);
  Future<void> logout(String refreshToken);

  /// Anonymizes the signed-in user's account on the server. Needs the current password.
  Future<void> deleteAccount(String password);

  /// Changes the signed-in user's password. The server signs out every other device and
  /// returns a fresh token pair for this one.
  Future<Tokens> changePassword(String currentPassword, String newPassword);
}

class DioAuthRepository implements AuthRepository {
  DioAuthRepository(this._client);
  final ApiClient _client;

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    }
  }

  Future<Tokens> _tokens(String path, Map<String, dynamic> body) => _run(() async {
        final res = await _client.dio.post<Map<String, dynamic>>(path, data: body, options: ApiClient.noAuth);
        return Tokens.fromJson(res.data!);
      });

  @override
  Future<Tokens> login(String email, String password) =>
      _tokens('/auth/login', {'email': email, 'password': password});

  @override
  Future<Tokens> otpLogin(String identifier, String otp) =>
      _tokens('/auth/otp/login', {'identifier': identifier, 'otp': otp});

  @override
  Future<void> sendOtp(String identifier, String purpose) => _run(() => _client.dio.post<void>(
        '/auth/otp/send',
        data: {'identifier': identifier, 'purpose': purpose},
        options: ApiClient.noAuth,
      ));

  @override
  Future<void> resetPassword(String email, String otp, String newPassword) => _run(() => _client.dio.post<void>(
        '/auth/password/reset',
        data: {'email': email, 'otp': otp, 'newPassword': newPassword},
        options: ApiClient.noAuth,
      ));

  @override
  Future<void> logout(String refreshToken) => _run(() => _client.dio.post<void>(
        '/auth/logout',
        data: {'refreshToken': refreshToken},
        options: ApiClient.noAuth,
      ));

  @override
  Future<void> deleteAccount(String password) =>
      _run(() => _client.dio.post<void>('/auth/delete-account', data: {'password': password}));

  @override
  Future<Tokens> changePassword(String currentPassword, String newPassword) => _run(() async {
        final res = await _client.dio.post<Map<String, dynamic>>('/auth/change-password',
            data: {'currentPassword': currentPassword, 'newPassword': newPassword});
        return Tokens.fromJson(res.data!);
      });
}
