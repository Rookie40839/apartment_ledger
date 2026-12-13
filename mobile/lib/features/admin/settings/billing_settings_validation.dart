import '../../../core/money.dart';
import 'settings_repository.dart';

class SettingsCheck {
  const SettingsCheck.ok(BillingSettings this.settings) : error = null;
  const SettingsCheck.error(String this.error) : settings = null;
  final BillingSettings? settings;
  final String? error;
}

/// A value stored in hundredths (paise, or basis points) as plain text for a field,
/// e.g. 150050 -> "1500.50", 150 -> "1.50".
String hundredthsText(int value) => '${value ~/ 100}.${(value % 100).toString().padLeft(2, '0')}';

/// Checks the form against the rules the database enforces (the server itself does
/// not validate this body, so a bad value would come back as a generic 500).
/// Amounts are parsed as text, never as a double.
SettingsCheck validateBillingSettings({
  required String maintenanceText,
  required String dueDayText,
  required String lateFeeType,
  required String lateFeeText,
  DateTime? lateFeeEffectiveFrom,
}) {
  final maintenance = parseRupeesToPaise(maintenanceText);
  if (maintenance == null) {
    return const SettingsCheck.error('Enter the maintenance amount in rupees, with at most 2 decimals.');
  }
  if (maintenance <= 0) return const SettingsCheck.error('The maintenance amount must be more than zero.');

  final dayText = dueDayText.trim();
  final day = RegExp(r'^\d{1,2}$').hasMatch(dayText) ? int.parse(dayText) : null;
  if (day == null || day < 1 || day > 28) {
    return const SettingsCheck.error('The due day must be a whole number from 1 to 28.');
  }

  final percentage = lateFeeType == 'PERCENTAGE';
  if (!percentage && lateFeeType != 'FLAT') return const SettingsCheck.error('Choose a late fee type.');

  int? fee;
  final feeText = lateFeeText.trim();
  if (feeText.isNotEmpty) {
    // Rupees to paise and percent to basis points are the same step: x100, at most 2 decimals.
    fee = parseRupeesToPaise(feeText);
    if (fee == null) {
      return SettingsCheck.error(percentage
          ? 'Enter the late fee as a percentage, with at most 2 decimals.'
          : 'Enter the late fee in rupees, with at most 2 decimals.');
    }
    if (percentage && fee > 10000) return const SettingsCheck.error('The late fee cannot be more than 100%.');
  }

  return SettingsCheck.ok(BillingSettings(
    maintenancePaise: maintenance,
    dueDay: day,
    lateFeeType: lateFeeType,
    lateFeeValue: fee,
    lateFeeEffectiveFrom: lateFeeEffectiveFrom,
  ));
}
