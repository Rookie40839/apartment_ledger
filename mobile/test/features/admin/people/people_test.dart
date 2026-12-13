import 'package:apartment_ledger/features/admin/people/flats_screen.dart' show parseFloor;
import 'package:apartment_ledger/features/admin/people/invites_screen.dart' show inviteStatus, roleLabel;
import 'package:apartment_ledger/features/admin/people/people_repository.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('parseFloor', () {
    test('empty means not set', () {
      expect(parseFloor('  ').ok, isTrue);
      expect(parseFloor('').floor, isNull);
    });
    test('whole numbers parse, including ground floor and basements', () {
      expect(parseFloor('3').floor, 3);
      expect(parseFloor('0').floor, 0);
      expect(parseFloor('-1').floor, -1);
    });
    test('anything else is rejected', () {
      expect(parseFloor('2.5').ok, isFalse);
      expect(parseFloor('two').ok, isFalse);
    });
  });

  group('Flat.fromJson', () {
    test('reads residents and builds a label with the block', () {
      final f = Flat.fromJson({
        'id': 'f1',
        'flatNumber': '101',
        'block': 'A',
        'floor': 1,
        'status': 'OCCUPIED',
        'residents': [
          {'id': 'r1', 'fullName': 'Asha', 'email': 'a@x.com', 'aptCode': 'APT-1', 'status': 'ACTIVE'},
          {'id': 'r2', 'fullName': 'Ravi', 'status': 'INACTIVE'},
        ],
      });
      expect(f.label, 'A-101');
      expect(f.residents.length, 2);
      expect(f.residents[0].active, isTrue);
      expect(f.residents[1].active, isFalse);
    });

    test('works without block, floor or residents', () {
      final f = Flat.fromJson({'id': 'f2', 'flatNumber': '7'});
      expect(f.label, '7');
      expect(f.floor, isNull);
      expect(f.residents, isEmpty);
      expect(f.status, 'VACANT');
    });
  });

  group('Invite', () {
    Invite make({bool used = false, String? exp}) => Invite.fromJson({
          'id': 'i1',
          'email': 'n@x.com',
          'targetRole': 'ACCOUNTANT',
          'used': used,
          if (exp != null) 'expiresAt': exp,
        });
    final now = DateTime.utc(2026, 12, 8);

    test('status is Used, Expired or Pending', () {
      expect(inviteStatus(make(used: true), now), 'Used');
      expect(inviteStatus(make(exp: '2026-12-01T00:00:00Z'), now), 'Expired');
      expect(inviteStatus(make(exp: '2026-12-15T00:00:00Z'), now), 'Pending');
    });

    test('roleLabel falls back to the raw code', () {
      expect(roleLabel('ACCOUNTANT'), 'Accountant');
      expect(roleLabel('SOMETHING'), 'SOMETHING');
    });

    test('the code is only present when the server sends it', () {
      expect(make().rawToken, isNull);
      expect(Invite.fromJson({'id': 'i', 'email': 'e', 'targetRole': 'ADMIN', 'used': false, 'rawToken': 'abc'}).rawToken, 'abc');
    });
  });
}
