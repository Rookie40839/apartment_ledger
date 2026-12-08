import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/features/helpdesk/attachment_uploader.dart';
import 'package:apartment_ledger/features/helpdesk/helpdesk_repository.dart';

final _now = DateTime.utc(2026, 12, 8, 12);

Complaint _c(String status, {DateTime? resolvedAt}) => Complaint(
      id: 'c1',
      title: 'Leak',
      description: 'Water',
      status: status,
      createdAt: _now.subtract(const Duration(days: 20)),
      resolvedAt: resolvedAt,
    );

void main() {
  group('canReopen', () {
    test('day 6 after resolution: yes', () {
      expect(canReopen(_c('RESOLVED', resolvedAt: _now.subtract(const Duration(days: 6))), _now), isTrue);
    });
    test('exactly 7 days: yes (the server only rejects older than 7 days)', () {
      expect(canReopen(_c('RESOLVED', resolvedAt: _now.subtract(const Duration(days: 7))), _now), isTrue);
    });
    test('7 days and a second: no', () {
      final at = _now.subtract(const Duration(days: 7, seconds: 1));
      expect(canReopen(_c('RESOLVED', resolvedAt: at), _now), isFalse);
    });
    test('day 8: no', () {
      expect(canReopen(_c('RESOLVED', resolvedAt: _now.subtract(const Duration(days: 8))), _now), isFalse);
    });
    test('closed within the window: yes', () {
      expect(canReopen(_c('CLOSED', resolvedAt: _now.subtract(const Duration(days: 2))), _now), isTrue);
    });
    test('not resolved: no', () {
      expect(canReopen(_c('OPEN'), _now), isFalse);
      expect(canReopen(_c('IN_PROGRESS', resolvedAt: _now), _now), isFalse);
    });
    test('resolved but no resolution time: no', () {
      expect(canReopen(_c('RESOLVED'), _now), isFalse);
    });
  });

  group('Complaint.fromJson', () {
    test('parses the server shape', () {
      final c = Complaint.fromJson({
        'id': 'x',
        'ticketId': 'HD-001',
        'title': 'Leak',
        'description': 'Water',
        'status': 'RESOLVED',
        'createdAt': '2026-12-01T10:00:00+05:30',
        'resolvedAt': '2026-12-05T10:00:00+05:30',
      });
      expect(c.ticketId, 'HD-001');
      expect(c.resolvedAt, isNotNull);
    });
    test('a missing status or date is an error', () {
      expect(() => Complaint.fromJson({'id': 'x', 'title': 't', 'createdAt': '2026-12-01T10:00:00Z'}),
          throwsFormatException);
      expect(() => Complaint.fromJson({'id': 'x', 'title': 't', 'status': 'OPEN'}), throwsFormatException);
    });
  });

  group('contentTypeFor', () {
    test('accepts the types the server accepts, in any case', () {
      expect(contentTypeFor('a.jpg'), 'image/jpeg');
      expect(contentTypeFor('A.JPEG'), 'image/jpeg');
      expect(contentTypeFor('a.png'), 'image/png');
      expect(contentTypeFor('a.webp'), 'image/webp');
    });
    test('rejects everything else', () {
      expect(contentTypeFor('a.heic'), isNull);
      expect(contentTypeFor('a.gif'), isNull);
      expect(contentTypeFor('noextension'), isNull);
    });
  });
}
