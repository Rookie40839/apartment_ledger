import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/auth/register/registration_validation.dart';
import 'package:flutter_test/flutter_test.dart';

const _t = '1b9d6bcd-bbfd-4b2d-9b5d-ab8dfbbd4bed';

void main() {
  group('parseInviteToken', () {
    test('a bare code passes through', () => expect(parseInviteToken(_t), _t));

    test('surrounding whitespace and line breaks are dropped', () {
      expect(parseInviteToken('  $_t \n'), _t);
      expect(parseInviteToken('1b9d6bcd-bbfd-4b2d-\n9b5d-ab8dfbbd4bed'), _t);
    });

    test('upper case is lowered (the server hashes the exact string)', () {
      expect(parseInviteToken(_t.toUpperCase()), _t);
    });

    test('a code without hyphens gets them back', () {
      expect(parseInviteToken(_t.replaceAll('-', '')), _t);
    });

    test('the token is taken from a full invite link', () {
      expect(parseInviteToken('/register/resident?token=$_t'), _t);
      expect(parseInviteToken('https://app.example.com/register/admin?token=${_t.toUpperCase()}'), _t);
      expect(parseInviteToken('https://x.com/register/resident?ref=wa&token=$_t#top'), _t);
    });

    test('garbage, empty and near-misses are rejected', () {
      expect(parseInviteToken(''), isNull);
      expect(parseInviteToken('   '), isNull);
      expect(parseInviteToken('hello'), isNull);
      expect(parseInviteToken(_t.substring(1)), isNull);
      expect(parseInviteToken('${_t}0'), isNull);
      expect(parseInviteToken(_t.replaceFirst('1', 'g')), isNull);
      expect(parseInviteToken('https://x.com/register/resident?token='), isNull);
      expect(parseInviteToken('https://x.com/register/resident?token=%zz'), isNull);
    });
  });

  group('inviteKindFor', () {
    test('resident and the three staff roles map; others do not', () {
      expect(inviteKindFor('RESIDENT'), InviteKind.resident);
      for (final r in ['ADMIN', 'ACCOUNTANT', 'AUDITOR']) {
        expect(inviteKindFor(r), InviteKind.staff, reason: r);
      }
      expect(inviteKindFor('SUPER_ADMIN'), isNull);
      expect(inviteKindFor('resident'), isNull);
    });
  });

  group('invite errors in plain words', () {
    test('lookup: unknown, used or expired, and anything else', () {
      expect(inviteLookupError(const ApiError('Invite not found', status: 404)), contains('could not find'));
      expect(inviteLookupError(const ApiError('Invite is expired or already used', status: 400)),
          contains('expired or was already used'));
      expect(inviteLookupError(const ApiError('Too many attempts.', status: 429)), 'Too many attempts.');
    });

    test('submit: stale invite, taken email, society duplicate, society 500', () {
      expect(registrationError(const ApiError('Invite token has expired', status: 400)), contains('expired'));
      expect(registrationError(const ApiError('Invite token already used', status: 400)), contains('already used'));
      expect(registrationError(const ApiError('Invalid invite token', status: 400)), contains('not valid'));
      expect(registrationError(const ApiError('Email already registered', status: 409)), contains('Sign in instead'));
      expect(
        registrationError(const ApiError('Society already registered in this PIN code', status: 409), society: true),
        contains('invite'),
      );
      expect(registrationError(const ApiError('The server had a problem.', status: 500), society: true),
          contains('admin email'));
      expect(registrationError(const ApiError('The server had a problem.', status: 500)), 'The server had a problem.');
    });
  });

  test('location match messages follow the server thresholds; waiting accounts get the approval message', () {
    expect(locationMatchMessage('GREEN'), contains('matches'));
    expect(locationMatchMessage('YELLOW'), contains('1 km'));
    expect(locationMatchMessage('RED'), contains('1 km'));
    expect(locationMatchMessage(null), isNull);
    for (final m in ['GREEN', 'YELLOW', 'RED']) {
      expect(locationMatchMessage(m), isNot(contains('100m')));
      expect(locationMatchMessage(m), isNot(contains('approval')));
    }
    const other = 'This invite was sent to another email address. Ask your committee for an invite to your own email.';
    expect(registrationError(const ApiError(other, status: 400)), other);
    expect(approvalWaitMessage(staff: true), contains('every staff account'));
    expect(approvalWaitMessage(), allOf(contains('waiting for approval'), contains('admin')));
    expect(approvalWaitMessage(society: true), contains('society is waiting for approval'));
  });
}
