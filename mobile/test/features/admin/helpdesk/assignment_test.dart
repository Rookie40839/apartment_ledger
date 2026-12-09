import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_repository.dart';
import 'package:apartment_ledger/features/helpdesk/helpdesk_repository.dart';

void main() {
  final base = {
    'id': 'c1',
    'title': 'Leak',
    'description': 'Tap leaking',
    'status': 'OPEN',
    'createdAt': '2026-12-01T10:00:00Z',
  };

  test('a complaint with no assignee parses as unassigned', () {
    expect(Complaint.fromJson(base).assignedTo, isNull);
  });

  test('assignedTo is read from the server response', () {
    expect(Complaint.fromJson({...base, 'assignedTo': 'a1'}).assignedTo, 'a1');
  });

  test('an assignee needs id, name and role', () {
    final a = Assignee.fromJson({'id': 'a1', 'fullName': 'Ravi Kumar', 'role': 'ADMIN'});
    expect(a.fullName, 'Ravi Kumar');
    expect(() => Assignee.fromJson({'id': 'a1', 'role': 'ADMIN'}), throwsFormatException);
  });
}
