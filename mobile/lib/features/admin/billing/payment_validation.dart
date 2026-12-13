import '../../../core/money.dart';

class PaymentCheck {
  const PaymentCheck.ok(int this.amountPaise) : error = null;
  const PaymentCheck.error(String this.error) : amountPaise = null;
  final int? amountPaise;
  final String? error;
}

/// Checks an offline payment the same way the server will, so mistakes show up before sending.
/// [amountText] is what the user typed in rupees; it is parsed as text, never as a double.
PaymentCheck validateOfflinePayment({
  required String amountText,
  required int outstandingPaise,
  required DateTime date,
  required DateTime now,
}) {
  final paise = parseRupeesToPaise(amountText);
  if (paise == null) return const PaymentCheck.error('Enter the amount in rupees, with at most 2 decimals.');
  if (paise <= 0) return const PaymentCheck.error('The amount must be more than zero.');
  if (paise > outstandingPaise) {
    return PaymentCheck.error('The amount cannot be more than the outstanding ${formatPaise(outstandingPaise)}.');
  }
  final day = DateTime(date.year, date.month, date.day);
  final today = DateTime(now.year, now.month, now.day);
  if (day.isAfter(today)) return const PaymentCheck.error('The payment date cannot be in the future.');
  return PaymentCheck.ok(paise);
}
