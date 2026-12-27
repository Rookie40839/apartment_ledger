import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:apartment_ledger/features/admin/billing/payment_review.dart';
import 'package:flutter_test/flutter_test.dart';

/// L2: what the confirmer sees and sends when part of a payment becomes credit.
void main() {
  final preview = ConfirmPreview.fromJson({
    'paymentDate': '2026-12-10',
    'lateFeeRemovedPaise': 0,
    'creditPaise': 50000,
    'creditPaysMonths': ['2026-11-01'],
  });

  test('credit alone needs review, and confirm sends the amount the screen showed', () {
    expect(preview.needsReview, isTrue);
    expect(preview.body, {'expectedLateFeeRemovedPaise': 0, 'expectedCreditPaise': 50000, 'expectedLateFeeAddedPaise': 0});
    expect(ConfirmPreview.fromJson({'lateFeeRemovedPaise': 0}).needsReview, isFalse);
  });

  test('a held-back late fee that confirming adds needs review and is sent back', () {
    final adds = ConfirmPreview.fromJson({'lateFeeRemovedPaise': 0, 'lateFeeAddedPaise': 5000});
    expect(adds.needsReview, isTrue);
    expect(adds.body['expectedLateFeeAddedPaise'], 5000);
  });

  test('the lines name the credit, the flat and the bill it pays first', () {
    final lines = creditLines(preview, flat: 'ZAA001');
    expect(lines.first, contains('500.00'));
    expect(lines.first, endsWith('will be kept as credit for ZAA001.'));
    expect(lines.last, 'It will pay November 2026 first.');
    expect(creditLines(const ConfirmPreview(creditPaise: 100)).length, 1);
    expect(creditLines(const ConfirmPreview()), isEmpty);
  });
}
