import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/money.dart';

void main() {
  group('formatPaise', () {
    test('zero and sub-rupee amounts', () {
      expect(formatPaise(0), '₹0.00');
      expect(formatPaise(5), '₹0.05');
    });
    test('Indian grouping', () {
      expect(formatPaise(12345650), '₹1,23,456.50');
      expect(formatPaise(99900), '₹999.00');
      expect(formatPaise(100000), '₹1,000.00');
    });
    test('crores', () {
      expect(formatPaise(10000000000), '₹10,00,00,000.00');
    });
    test('negative', () {
      expect(formatPaise(-1000), '-₹10.00');
    });
  });

  group('parseRupeesToPaise', () {
    test('accepts whole and decimal amounts exactly', () {
      expect(parseRupeesToPaise('10'), 1000);
      expect(parseRupeesToPaise('10.5'), 1050);
      expect(parseRupeesToPaise('10.55'), 1055);
      expect(parseRupeesToPaise(' 0.01 '), 1);
    });
    test('rejects everything else', () {
      expect(parseRupeesToPaise('10.555'), isNull);
      expect(parseRupeesToPaise(''), isNull);
      expect(parseRupeesToPaise('abc'), isNull);
      expect(parseRupeesToPaise('-5'), isNull);
      expect(parseRupeesToPaise('1,000'), isNull);
    });
  });
}
