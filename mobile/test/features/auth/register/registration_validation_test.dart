import 'package:apartment_ledger/features/auth/register/registration_validation.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('requiredText: blank, too long, fine', () {
    expect(requiredText('  ', 'city'), 'Enter the city.');
    expect(requiredText(null, 'city'), isNotNull);
    expect(requiredText('a' * 101, 'city', max: 100), isNotNull);
    expect(requiredText('a' * 100, 'city', max: 100), isNull);
  });

  test('email', () {
    expect(validateEmail(''), isNotNull);
    expect(validateEmail('asha'), isNotNull);
    expect(validateEmail('asha@x'), isNotNull);
    expect(validateEmail('a sha@x.com'), isNotNull);
    expect(validateEmail(' asha@x.com '), isNull);
  });

  test('password is 8 or more characters, confirmation must match', () {
    expect(validatePassword(''), isNotNull);
    expect(validatePassword('1234567'), isNotNull);
    expect(validatePassword('12345678'), isNull);
    expect(validatePasswordConfirm('abc', 'abd'), isNotNull);
    expect(validatePasswordConfirm('abcdefgh', 'abcdefgh'), isNull);
  });

  test('mobile: Indian 10-digit, with optional +91 or 0, ignoring spaces and dashes', () {
    expect(validateMobile('98765 43210'), isNull);
    expect(validateMobile('+91 98765-43210'), isNull);
    expect(validateMobile('098765 43210'), isNull);
    expect(cleanMobile('+91 (98765) 43-210'), '+919876543210');
    expect(validateMobile(''), isNotNull);
    expect(validateMobile('12345'), isNotNull);
    expect(validateMobile('1234567890'), isNotNull); // must start 6-9
    expect(validateMobile('98765432101'), isNotNull);
  });

  test('PIN is exactly six digits', () {
    expect(validatePin('560001'), isNull);
    expect(validatePin(' 560001 '), isNull);
    expect(validatePin('56001'), isNotNull);
    expect(validatePin('ABCDEF'), isNotNull); // the server would accept this
  });

  test('flat count is a whole number of at least 1', () {
    expect(validateFlatCount('40'), isNull);
    expect(validateFlatCount('0'), isNotNull);
    expect(validateFlatCount('4.5'), isNotNull);
    expect(validateFlatCount(''), isNotNull);
  });

  test('manual coordinates stay in range', () {
    expect(validateLatitude('12.9716'), isNull);
    expect(validateLatitude('-90'), isNull);
    expect(validateLatitude('90.1'), isNotNull);
    expect(validateLatitude('north'), isNotNull);
    expect(validateLongitude('77.5946'), isNull);
    expect(validateLongitude('180'), isNull);
    expect(validateLongitude('-180.5'), isNotNull);
    expect(validateLongitude(''), isNotNull);
  });
}
