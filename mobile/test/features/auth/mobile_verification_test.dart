import 'package:apartment_ledger/core/phone_verification.dart';
import 'package:apartment_ledger/features/auth/register/mobile_verification.dart';
import 'package:apartment_ledger/features/auth/register/registration_validation.dart';
import 'package:flutter_test/flutter_test.dart';

class _Verifier implements PhoneVerifier {
  final sent = <String>[];
  bool failSend = false;
  bool wrongCode = false;

  @override
  Future<void> sendCode(String e164) async {
    if (failSend) throw const PhoneVerificationException('Too many attempts.');
    sent.add(e164);
  }

  @override
  Future<String> confirm(String code) async {
    if (wrongCode) throw const PhoneVerificationException('That code is not correct.');
    return 'id-token';
  }
}

void main() {
  test('numbers are normalised to E.164 like the server does', () {
    expect(toE164('98765 43210'), '+919876543210');
    expect(toE164('09876543210'), '+919876543210');
    expect(toE164('+91 98765-43210'), '+919876543210');
    expect(toE164('91-9876543210'), '+919876543210');
  });

  test('send, then confirm, verifies exactly the number that was entered', () async {
    final v = _Verifier();
    final c = MobileVerification(v);
    await c.sendCode('98765 43210');
    expect(v.sent, ['+919876543210']);
    expect(c.stage, VerifyStage.codeSent);

    await c.confirm('123456', '9876543210');
    expect(c.stage, VerifyStage.verified);
    expect(c.token, 'id-token');
    expect(c.isVerifiedFor('+91 98765 43210'), isTrue);
    expect(c.isVerifiedFor('9123456789'), isFalse);
  });

  test('editing the number after verifying discards the verification', () async {
    final c = MobileVerification(_Verifier());
    await c.sendCode('9876543210');
    await c.confirm('123456', '9876543210');
    c.numberChanged('9876543211');
    expect(c.stage, VerifyStage.idle);
    expect(c.token, isNull);
    expect(c.isVerifiedFor('9876543211'), isFalse);
  });

  test('reformatting the same number keeps the verification', () async {
    final c = MobileVerification(_Verifier());
    await c.sendCode('9876543210');
    await c.confirm('123456', '9876543210');
    c.numberChanged('+91 98765 43210');
    expect(c.stage, VerifyStage.verified);
  });

  test('a wrong code keeps the user on the code step with the message', () async {
    final v = _Verifier()..wrongCode = true;
    final c = MobileVerification(v);
    await c.sendCode('9876543210');
    await c.confirm('000000', '9876543210');
    expect(c.stage, VerifyStage.codeSent);
    expect(c.error, 'That code is not correct.');
    expect(c.token, isNull);
  });

  test('a send failure returns to idle with the message; an invalid number is not sent', () async {
    final v = _Verifier()..failSend = true;
    final c = MobileVerification(v);
    await c.sendCode('9876543210');
    expect(c.stage, VerifyStage.idle);
    expect(c.error, 'Too many attempts.');

    final fresh = _Verifier();
    final c2 = MobileVerification(fresh);
    await c2.sendCode('12345');
    expect(fresh.sent, isEmpty);
  });
}
