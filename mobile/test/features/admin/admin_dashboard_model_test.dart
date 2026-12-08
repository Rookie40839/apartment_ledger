import 'package:apartment_ledger/features/admin/admin_dashboard_repository.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('AdminDashboard.fromJson', () {
    test('reads all five fields', () {
      final d = AdminDashboard.fromJson({
        'totalFlats': 40,
        'activeResidents': 52,
        'openComplaints': 3,
        'totalOverdueAmount': 1250050,
        'pendingApprovalCount': 2,
      });
      expect(d.totalFlats, 40);
      expect(d.activeResidents, 52);
      expect(d.openComplaints, 3);
      expect(d.totalOverdueAmount, 1250050);
      expect(d.pendingApprovalCount, 2);
    });

    test('a missing field is an error, not zero', () {
      expect(
        () => AdminDashboard.fromJson({'totalFlats': 40}),
        throwsA(isA<FormatException>()),
      );
    });
  });
}
