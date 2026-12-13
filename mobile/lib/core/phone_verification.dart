import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'providers.dart';
import 'push.dart' show ensureFirebaseInitialized;

class PhoneVerificationException implements Exception {
  const PhoneVerificationException(this.message);
  final String message;
  @override
  String toString() => message;
}

/// Proves a phone number belongs to the user by SMS. Behind an interface so screens can be tested.
abstract class PhoneVerifier {
  /// Sends an SMS code to [e164] (for example +919876543210).
  Future<void> sendCode(String e164);

  /// Checks the code and returns the Firebase ID token the server verifies.
  Future<String> confirm(String code);
}

class FirebasePhoneVerifier implements PhoneVerifier {
  String? _verificationId;
  int? _resendToken;
  String? _autoToken; // set when Android reads the SMS by itself

  static String _message(FirebaseAuthException e) => switch (e.code) {
        'invalid-phone-number' => 'That mobile number is not valid.',
        'too-many-requests' => 'Too many attempts. Please try again later.',
        'invalid-verification-code' => 'That code is not correct.',
        'session-expired' || 'code-expired' => 'The code expired. Request a new one.',
        'network-request-failed' => 'No connection. Check your internet and try again.',
        _ => 'Could not verify the number. Please try again.',
      };

  @override
  Future<void> sendCode(String e164) async {
    if (!await ensureFirebaseInitialized()) {
      throw const PhoneVerificationException('Phone verification is not set up in this build.');
    }
    _autoToken = null;
    final sent = Completer<void>();
    try {
      await FirebaseAuth.instance.verifyPhoneNumber(
        phoneNumber: e164,
        timeout: const Duration(seconds: 60),
        forceResendingToken: _resendToken,
        verificationCompleted: (credential) async {
          try {
            final user = await FirebaseAuth.instance.signInWithCredential(credential);
            _autoToken = await user.user?.getIdToken();
            await FirebaseAuth.instance.signOut();
          } catch (_) {
            // The user can still type the code.
          }
          if (!sent.isCompleted) sent.complete();
        },
        verificationFailed: (e) {
          if (!sent.isCompleted) sent.completeError(PhoneVerificationException(_message(e)));
        },
        codeSent: (id, resendToken) {
          _verificationId = id;
          _resendToken = resendToken;
          if (!sent.isCompleted) sent.complete();
        },
        codeAutoRetrievalTimeout: (id) => _verificationId = id,
      );
      await sent.future.timeout(const Duration(seconds: 90));
    } on TimeoutException {
      throw const PhoneVerificationException('The code did not arrive in time. Please try again.');
    } on FirebaseAuthException catch (e) {
      throw PhoneVerificationException(_message(e));
    }
  }

  @override
  Future<String> confirm(String code) async {
    final auto = _autoToken;
    if (auto != null) return auto;
    final id = _verificationId;
    if (id == null) throw const PhoneVerificationException('Request a code first.');
    try {
      final credential = PhoneAuthProvider.credential(verificationId: id, smsCode: code.trim());
      final user = await FirebaseAuth.instance.signInWithCredential(credential);
      final token = await user.user?.getIdToken(true);
      await FirebaseAuth.instance.signOut(); // Firebase is only used to prove the number, not to sign in.
      if (token == null) throw const PhoneVerificationException('Could not verify the number. Please try again.');
      return token;
    } on FirebaseAuthException catch (e) {
      throw PhoneVerificationException(_message(e));
    }
  }
}

final phoneVerifierProvider = Provider<PhoneVerifier>((ref) => FirebasePhoneVerifier());

/// Whether the server wants registrations to carry a verified mobile number. If the server cannot be
/// reached this says no; the server still enforces its own setting.
final smsVerificationRequiredProvider = FutureProvider.autoDispose<bool>((ref) async {
  try {
    final res = await ref.watch(apiClientProvider).dio.get<Map<String, dynamic>>('/app/config');
    return res.data?['smsVerificationRequired'] == true;
  } catch (_) {
    return false;
  }
});
