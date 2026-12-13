import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_repository.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_screen.dart' show matchesFilter;
import 'package:apartment_ledger/features/helpdesk/helpdesk_repository.dart';
import 'package:flutter_test/flutter_test.dart';

Complaint _c(String status) => Complaint.fromJson({
      'id': 'c1',
      'title': 'Leak',
      'status': status,
      'createdAt': '2026-12-01T10:00:00Z',
      'aptCode': 'A-101',
    });

void main() {
  test('Complaint reads aptCode on the admin list', () {
    expect(_c('OPEN').aptCode, 'A-101');
  });

  group('nextStatuses', () {
    List<String> codes(String s) => [for (final (code, _) in nextStatuses(s)) code];

    test('offers exactly the server-allowed transitions', () {
      expect(codes('OPEN').toSet(), {'IN_PROGRESS', 'CLOSED'});
      expect(codes('IN_PROGRESS').toSet(), {'RESOLVED', 'OPEN'});
      expect(codes('RESOLVED').toSet(), {'CLOSED', 'OPEN'});
      expect(codes('CLOSED'), isEmpty, reason: 'only the resident can reopen a closed complaint');
    });
    test('resolving, and closing an untouched complaint, ask for a note', () {
      expect(statusNeedsNote('IN_PROGRESS', 'RESOLVED'), isTrue);
      expect(statusNeedsNote('OPEN', 'CLOSED'), isTrue);
      expect(statusNeedsNote('RESOLVED', 'CLOSED'), isFalse);
      expect(statusNeedsNote('OPEN', 'IN_PROGRESS'), isFalse);
      expect(statusNeedsNote('RESOLVED', 'OPEN'), isFalse);
    });
    test('only sends real status values, never REOPEN', () {
      for (final s in ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED']) {
        expect(codes(s), isNot(contains('REOPEN')));
      }
    });
    test('never offers the status it is already in', () {
      for (final s in ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED']) {
        expect(codes(s), isNot(contains(s)));
      }
    });
  });

  test('matchesFilter groups open and in-progress as active', () {
    expect(matchesFilter(_c('OPEN'), 'ACTIVE'), isTrue);
    expect(matchesFilter(_c('IN_PROGRESS'), 'ACTIVE'), isTrue);
    expect(matchesFilter(_c('RESOLVED'), 'ACTIVE'), isFalse);
    expect(matchesFilter(_c('CLOSED'), 'CLOSED'), isTrue);
    expect(matchesFilter(_c('CLOSED'), 'ALL'), isTrue);
  });
}
