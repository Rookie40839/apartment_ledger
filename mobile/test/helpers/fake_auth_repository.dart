import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/token_store.dart';
import 'package:apartment_ledger/features/auth/auth_repository.dart';

class FakeAuthRepository implements AuthRepository {
  Tokens? loginResult;
  Tokens? otpResult;
  ApiError? failWith;
  bool logoutThrows = false;
  final List<String> loggedOut = [];
  final List<String> otpSentTo = [];
  final List<String> otpPurposes = [];

  @override
  Future<Tokens> login(String email, String password) async {
    if (failWith != null) throw failWith!;
    return loginResult!;
  }

  @override
  Future<Tokens> otpLogin(String identifier, String otp) async {
    if (failWith != null) throw failWith!;
    return otpResult!;
  }

  @override
  Future<void> sendOtp(String identifier, String purpose) async {
    otpSentTo.add(identifier);
    otpPurposes.add(purpose);
  }

  @override
  Future<void> resetPassword(String email, String otp, String newPassword) async {}

  @override
  Future<void> logout(String refreshToken) async {
    loggedOut.add(refreshToken);
    if (logoutThrows) throw const ApiError('offline');
  }

  final List<String> deletedWith = [];
  final List<(String, String)> passwordChanges = [];
  Tokens? changePasswordResult;

  @override
  Future<Tokens> changePassword(String currentPassword, String newPassword) async {
    if (failWith != null) throw failWith!;
    passwordChanges.add((currentPassword, newPassword));
    return changePasswordResult!;
  }

  @override
  Future<void> deleteAccount(String password) async {
    if (failWith != null) throw failWith!;
    deletedWith.add(password);
  }
}
