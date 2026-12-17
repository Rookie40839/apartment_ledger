import 'package:apartment_ledger/features/admin/settings/audit_log_screen.dart' show actorLabel, humanizeCode;
import 'package:apartment_ledger/features/admin/settings/billing_settings_screen.dart' show lateFeeLabel;
import 'package:apartment_ledger/features/admin/settings/billing_settings_validation.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('BillingSettings.fromJson', () {
    test('reads a saved config', () {
      final s = BillingSettings.fromJson({
        'id': 'b1',
        'societyId': 's1',
        'defaultMaintenancePaise': 250000,
        'dueDayOfMonth': 10,
        'lateFeeType': 'FLAT',
        'lateFeeValuePaise': 20000,
        'lateFeeEffectiveFrom': '2024-01-01',
        'updatedAt': '2026-12-08T10:00:00+05:30',
      });
      expect(s.saved, isTrue);
      expect(s.maintenancePaise, 250000);
      expect(s.dueDay, 10);
      expect(s.lateFeeType, 'FLAT');
      expect(s.lateFeeValue, 20000);
      expect(s.lateFeeEffectiveFrom, DateTime(2024, 1, 1));
    });

    test('reads the unsaved default the server returns when no config exists', () {
      final s = BillingSettings.fromJson({
        'id': null,
        'societyId': 's1',
        'defaultMaintenancePaise': 0,
        'dueDayOfMonth': 10,
        'lateFeeType': 'FLAT',
        'lateFeeValuePaise': null,
        'lateFeeEffectiveFrom': null,
        'updatedAt': '2026-12-08T10:00:00Z',
      });
      expect(s.saved, isFalse);
      expect(s.lateFeeValue, isNull);
      expect(s.lateFeeEffectiveFrom, isNull);
    });

    test('a missing amount throws instead of becoming 0', () {
      expect(() => BillingSettings.fromJson({'dueDayOfMonth': 10, 'lateFeeType': 'FLAT'}), throwsFormatException);
      expect(
        () => BillingSettings.fromJson(
            {'defaultMaintenancePaise': 1, 'dueDayOfMonth': 10, 'lateFeeType': 'FLAT', 'lateFeeValuePaise': '5'}),
        throwsFormatException,
      );
    });

    test('toJson sends paise, the date as yyyy-MM-dd, and no societyId', () {
      final body = BillingSettings(
        maintenancePaise: 150050,
        dueDay: 5,
        lateFeeType: 'PERCENTAGE',
        lateFeeValue: 150,
        lateFeeEffectiveFrom: DateTime(2027, 2, 3),
      ).toJson();
      expect(body, {
        'defaultMaintenancePaise': 150050,
        'dueDayOfMonth': 5,
        'lateFeeType': 'PERCENTAGE',
        'lateFeeValuePaise': 150,
        'lateFeeEffectiveFrom': '2027-02-03',
      });
    });
  });

  group('validateBillingSettings', () {
    SettingsCheck check({
      String maintenance = '2500',
      String day = '10',
      String type = 'FLAT',
      String fee = '',
    }) =>
        validateBillingSettings(maintenanceText: maintenance, dueDayText: day, lateFeeType: type, lateFeeText: fee);

    test('valid input converts rupees to paise without float rounding', () {
      final s = check(maintenance: '2500.55', fee: '200.1').settings!;
      expect(s.maintenancePaise, 250055);
      expect(s.lateFeeValue, 20010);
      expect(s.dueDay, 10);
    });

    test('maintenance must be rupees with at most 2 decimals and above zero', () {
      expect(check(maintenance: '').error, isNotNull);
      expect(check(maintenance: '10.555').error, isNotNull);
      expect(check(maintenance: 'abc').error, isNotNull);
      expect(check(maintenance: '-5').error, isNotNull);
      expect(check(maintenance: '0').error, contains('more than zero'));
    });

    test('due day is a whole number from 1 to 28', () {
      expect(check(day: '1').settings!.dueDay, 1);
      expect(check(day: ' 28 ').settings!.dueDay, 28);
      expect(check(day: '0').error, isNotNull);
      expect(check(day: '29').error, isNotNull);
      expect(check(day: '5.5').error, isNotNull);
      expect(check(day: '').error, isNotNull);
    });

    test('an empty late fee means none', () {
      expect(check(fee: '  ').settings!.lateFeeValue, isNull);
    });

    test('percentage is stored as basis points and capped at 100%', () {
      expect(check(type: 'PERCENTAGE', fee: '1.5').settings!.lateFeeValue, 150);
      expect(check(type: 'PERCENTAGE', fee: '2.5').settings!.lateFeeValue, 250);
      expect(hundredthsText(250), '2.50');
      expect(check(type: 'PERCENTAGE', fee: '100').settings!.lateFeeValue, 10000);
      expect(check(type: 'PERCENTAGE', fee: '100.01').error, contains('100%'));
      expect(check(type: 'PERCENTAGE', fee: '1.555').error, contains('percentage'));
    });

    test('a flat late fee in a bad format is rejected', () {
      expect(check(fee: '20.999').error, contains('rupees'));
    });

    test('unknown late fee types are rejected', () {
      expect(check(type: 'DAILY').error, isNotNull);
    });
  });

  test('hundredthsText pads the fraction', () {
    expect(hundredthsText(150050), '1500.50');
    expect(hundredthsText(150), '1.50');
    expect(hundredthsText(5), '0.05');
  });

  test('lateFeeLabel shows rupees, a percentage or None', () {
    BillingSettings s(String type, int? v) =>
        BillingSettings(maintenancePaise: 1, dueDay: 1, lateFeeType: type, lateFeeValue: v);
    expect(lateFeeLabel(s('FLAT', 20000)), '₹200.00');
    expect(lateFeeLabel(s('PERCENTAGE', 150)), '1.50% of the bill');
    expect(lateFeeLabel(s('FLAT', null)), 'None');
    expect(lateFeeLabel(s('FLAT', 0)), 'None');
  });

  group('AuditEntry', () {
    AuditEntry make({String? role, String type = 'ADMIN'}) => AuditEntry.fromJson({
          'id': 'a1',
          'societyId': 's1',
          'actorId': 'u1',
          'actorType': type,
          'actorRole': role,
          'module': 'COMMUNITY',
          'action': 'CREATE_NOTICE',
          'recordType': 'Notice',
          'recordId': 'n1',
          'aptCode': null,
          'oldValue': null,
          'newValue': null,
          'enhanced': false,
          'ipAddress': null,
          'createdAt': '2026-12-08T10:15:00.123+05:30',
        });

    test('fromJson reads the fields the list shows', () {
      final e = make(role: 'ADMIN');
      expect(e.module, 'COMMUNITY');
      expect(e.action, 'CREATE_NOTICE');
      expect(e.recordType, 'Notice');
      expect(e.aptCode, isNull);
      expect(e.createdAt.toUtc(), DateTime.utc(2026, 12, 8, 4, 45, 0, 123));
    });

    test('fromJson throws on a missing time', () {
      expect(() => AuditEntry.fromJson({'id': 'a', 'module': 'M', 'action': 'A', 'actorType': 'ADMIN'}),
          throwsFormatException);
    });

    test('actorLabel shows admin and super admin both as Admin, and system jobs as System', () {
      expect(actorLabel(make(role: 'ADMIN')), 'Admin');
      expect(actorLabel(make(role: 'SUPER_ADMIN')), 'Admin');
      expect(actorLabel(make(role: 'ACCOUNTANT')), 'Accountant');
      expect(actorLabel(make(role: 'RESIDENT', type: 'RESIDENT')), 'Resident');
      expect(actorLabel(make(type: 'SYSTEM')), 'System');
    });

    test('humanizeCode', () {
      expect(humanizeCode('CREATE_NOTICE'), 'Create notice');
      expect(humanizeCode('HELPDESK'), 'Helpdesk');
    });
  });
}
