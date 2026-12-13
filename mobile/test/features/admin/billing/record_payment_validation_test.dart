import 'package:apartment_ledger/features/admin/billing/payment_validation.dart';
import 'package:apartment_ledger/features/admin/billing/generate_bills_screen.dart';
import 'package:flutter_test/flutter_test.dart';

PaymentCheck _check(String text, {int outstanding = 500000, DateTime? date}) => validateOfflinePayment(
      amountText: text,
      outstandingPaise: outstanding,
      date: date ?? DateTime(2026, 12, 8),
      now: DateTime(2026, 12, 8, 15),
    );

void main() {
  group('validateOfflinePayment', () {
    test('accepts whole and decimal rupees', () {
      expect(_check('10').amountPaise, 1000);
      expect(_check('10.5').amountPaise, 1050);
      expect(_check('10.55').amountPaise, 1055);
    });

    test('rejects three decimals and empty text', () {
      expect(_check('10.555').error, isNotNull);
      expect(_check('').error, isNotNull);
      expect(_check('abc').error, isNotNull);
    });

    test('rejects zero', () {
      expect(_check('0').error, isNotNull);
      expect(_check('0.00').error, isNotNull);
    });

    test('rejects more than outstanding, accepts exactly outstanding', () {
      expect(_check('5000.01').error, contains('outstanding'));
      expect(_check('5000').amountPaise, 500000);
    });

    test('rejects a future date, accepts today', () {
      expect(_check('10', date: DateTime(2026, 12, 9)).error, isNotNull);
      expect(_check('10', date: DateTime(2026, 12, 8)).error, isNull);
    });
  });

  test('billableMonths lists next month first and goes back 3 months', () {
    final m = billableMonths(DateTime(2026, 1, 15));
    expect(m.first, DateTime(2026, 2, 1));
    expect(m.last, DateTime(2025, 10, 1));
    expect(m.length, 5);
  });
}
