/// Money is always an int number of paise. Only these helpers turn it into text.

/// Formats paise as rupees with Indian digit grouping, e.g. 12345650 -> "₹1,23,456.50".
String formatPaise(int paise) {
  final negative = paise < 0;
  final abs = paise.abs();
  final rupees = (abs ~/ 100).toString();
  final fraction = (abs % 100).toString().padLeft(2, '0');
  return '${negative ? '-' : ''}₹${_groupIndian(rupees)}.$fraction';
}

String _groupIndian(String digits) {
  if (digits.length <= 3) return digits;
  final lastThree = digits.substring(digits.length - 3);
  var rest = digits.substring(0, digits.length - 3);
  final groups = <String>[];
  while (rest.length > 2) {
    groups.insert(0, rest.substring(rest.length - 2));
    rest = rest.substring(0, rest.length - 2);
  }
  if (rest.isNotEmpty) groups.insert(0, rest);
  return '${groups.join(',')},$lastThree';
}

final _rupeesPattern = RegExp(r'^\d+(\.\d{1,2})?$');

/// Parses text typed by a user ("10", "10.5", "10.55") into paise without floating point.
/// Returns null for anything else (empty, negative, more than 2 decimals, letters).
int? parseRupeesToPaise(String input) {
  final text = input.trim();
  if (!_rupeesPattern.hasMatch(text)) return null;
  final parts = text.split('.');
  final whole = int.parse(parts[0]);
  final fraction = parts.length == 2 ? int.parse(parts[1].padRight(2, '0')) : 0;
  return whole * 100 + fraction;
}
