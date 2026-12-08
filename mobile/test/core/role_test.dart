import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/role.dart';

void main() {
  test('parse accepts every backend role, any case, with or without ROLE_', () {
    expect(AppRole.parse('RESIDENT'), AppRole.resident);
    expect(AppRole.parse('admin'), AppRole.admin);
    expect(AppRole.parse('ROLE_ADMIN'), AppRole.admin);
    expect(AppRole.parse('ACCOUNTANT'), AppRole.accountant);
    expect(AppRole.parse('AUDITOR'), AppRole.auditor);
    expect(AppRole.parse('SUPER_ADMIN'), AppRole.superAdmin);
  });

  test('parse returns null for unknown or missing roles', () {
    expect(AppRole.parse('weird'), isNull);
    expect(AppRole.parse(''), isNull);
    expect(AppRole.parse(null), isNull);
  });

  test('only the auditor is read-only', () {
    for (final r in AppRole.values) {
      expect(r.canWrite, r != AppRole.auditor, reason: r.name);
    }
  });

  test('everyone but residents is staff and lands in /admin', () {
    expect(AppRole.resident.isStaff, isFalse);
    expect(AppRole.resident.homePath, '/resident');
    for (final r in AppRole.values.where((r) => r != AppRole.resident)) {
      expect(r.isStaff, isTrue, reason: r.name);
      expect(r.homePath, '/admin', reason: r.name);
    }
  });
}
