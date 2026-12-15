import 'settings_repository.dart';

const _maxName = 100;

class PaymentDetailsCheck {
  const PaymentDetailsCheck(this.errors, this.details);

  /// Field name to message.
  final Map<String, String> errors;

  /// The trimmed values to send; null while there are errors.
  final PaymentDetails? details;
}

/// M2: the same rules as PaymentDetailsService on the server, which has the final say.
/// Every field may be empty; the account number and the IFSC go together.
PaymentDetailsCheck checkPaymentDetails(PaymentDetails form) {
  String noSpaces(String s) => s.replaceAll(RegExp(r'\s'), '');
  final d = PaymentDetails(
    payeeName: form.payeeName.trim(),
    upiVpa: form.upiVpa.trim(),
    bankAccountName: form.bankAccountName.trim(),
    bankAccountNumber: noSpaces(form.bankAccountNumber),
    ifsc: noSpaces(form.ifsc).toUpperCase(),
    bankName: form.bankName.trim(),
    upiQrS3Key: form.upiQrS3Key,
  );
  bool bad(String value, String pattern) => value.isNotEmpty && !RegExp(pattern).hasMatch(value);

  final errors = <String, String>{
    if (bad(d.upiVpa, r'^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$'))
      'upiVpa': 'Enter a valid UPI ID, for example society@okaxis.',
    if (bad(d.bankAccountNumber, r'^[0-9]{6,18}$'))
      'bankAccountNumber': 'The account number must be 6 to 18 digits.'
    else if (d.bankAccountNumber.isEmpty && d.ifsc.isNotEmpty)
      'bankAccountNumber': 'Enter the account number for this IFSC.',
    if (bad(d.ifsc, r'^[A-Z]{4}0[A-Z0-9]{6}$'))
      'ifsc': 'Enter a valid IFSC, for example HDFC0001234.'
    else if (d.ifsc.isEmpty && d.bankAccountNumber.isNotEmpty)
      'ifsc': 'Enter the IFSC for this account.',
    for (final (key, value) in [
      ('payeeName', d.payeeName),
      ('bankAccountName', d.bankAccountName),
      ('bankName', d.bankName),
    ])
      if (value.length > _maxName) key: 'Keep this to $_maxName characters.',
  };
  return PaymentDetailsCheck(errors, errors.isEmpty ? d : null);
}
