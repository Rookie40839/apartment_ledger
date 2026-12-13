import 'package:apartment_ledger/features/admin/billing/billing_screen.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:flutter_test/flutter_test.dart';

Bill _b(String status, int paid, String due) => Bill(
    id: status, billingMonth: '2026-11-01', baseAmountPaise: 1000, lateFeePaise: 0, totalPaise: 1000,
    amountPaidPaise: paid, status: status, dueDate: due);

void main() {
  final today = DateTime(2026, 12, 13);
  final late = _b('PENDING', 0, '2026-12-01');
  final notDue = _b('PENDING', 0, '2026-12-20');
  final paid = _b('PAID', 1000, '2026-12-01');
  final voided = _b('VOID', 0, '2026-12-01');

  test('DS4 bill chips: Due, Overdue, Paid, Void, All', () {
    List<String> pick(String f) =>
        [for (final (n, b) in [('late', late), ('notDue', notDue), ('paid', paid), ('void', voided)]) if (adminBillMatches(b, f, today)) n];
    expect(pick('ALL'), ['late', 'notDue', 'paid', 'void']);
    expect(pick('DUE'), ['late', 'notDue']);
    expect(pick('OVERDUE'), ['late']);
    expect(pick('PAID'), ['paid']);
    expect(pick('VOID'), ['void']);
  });
}
