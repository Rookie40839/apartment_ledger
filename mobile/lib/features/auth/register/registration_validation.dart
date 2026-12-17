// Field checks for the registration forms. Each returns null when the value is fine,
// otherwise a message for the field. They mirror the server's bean validation
// (see docs/registration-auth-notes.md) and are stricter where the server is lax:
// PIN must be digits, mobile must look like an Indian number.

import '../../../core/api_error.dart';

String? requiredText(String? value, String label, {int? max}) {
  final v = value?.trim() ?? '';
  if (v.isEmpty) return 'Enter the $label.';
  if (max != null && v.length > max) return 'Keep the $label under ${max + 1} characters.';
  return null;
}

final _emailPattern = RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$');

String? validateEmail(String? value) {
  final v = value?.trim() ?? '';
  if (v.isEmpty) return 'Enter an email address.';
  if (!_emailPattern.hasMatch(v)) return 'That does not look like an email address.';
  return null;
}

String? validatePassword(String? value) {
  if (value == null || value.isEmpty) return 'Choose a password.';
  if (value.length < 8) return 'Use at least 8 characters.';
  return null;
}

String? validatePasswordConfirm(String? value, String password) =>
    value == password ? null : 'The passwords do not match.';

/// Removes spaces, dashes and brackets people type into phone numbers.
String cleanMobile(String value) => value.replaceAll(RegExp(r'[\s\-()]'), '');

final _indianNumber = RegExp(r'^(?:\+?91|0)?([6-9]\d{9})$');

/// The number in E.164 form, as Firebase reports a verified phone. Indian numbers typed with or without
/// +91, 91 or a leading 0 all become +91XXXXXXXXXX. Mirrors the server's normalisation.
String toE164(String value) {
  final cleaned = cleanMobile(value);
  final m = _indianNumber.firstMatch(cleaned);
  return m == null ? cleaned : '+91${m.group(1)}';
}

final _mobilePattern = RegExp(r'^(\+91|0)?[6-9]\d{9}$');

String? validateMobile(String? value) {
  final v = cleanMobile(value ?? '');
  if (v.isEmpty) return 'Enter a mobile number.';
  if (!_mobilePattern.hasMatch(v)) return 'Enter a 10-digit mobile number.';
  return null;
}

String? validatePin(String? value) {
  final v = value?.trim() ?? '';
  if (!RegExp(r'^\d{6}$').hasMatch(v)) return 'PIN code is 6 digits.';
  return null;
}

String? validateFlatCount(String? value) {
  final n = int.tryParse(value?.trim() ?? '');
  if (n == null || n < 1) return 'Enter the number of flats (1 or more).';
  return null;
}

String? _validateCoordinate(String? value, String label, int limit) {
  final n = double.tryParse(value?.trim() ?? '');
  if (n == null) return 'Enter the $label as a number, like ${label == 'latitude' ? '12.9716' : '77.5946'}.';
  if (n < -limit || n > limit) return 'The $label must be between -$limit and $limit.';
  return null;
}

String? validateLatitude(String? value) => _validateCoordinate(value, 'latitude', 90);
String? validateLongitude(String? value) => _validateCoordinate(value, 'longitude', 180);

final _uuidPattern = RegExp(r'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$');
final _hex32Pattern = RegExp(r'^[0-9a-f]{32}$');
final _tokenParam = RegExp(r'[?&]token=([^&#\s]+)');

/// Pulls the invite code out of what the user pasted: the bare code, or a whole invite link
/// (`.../register/resident?token=...`). Codes are lowercase UUIDs on the server and it compares
/// them by hash, so the result is lowercased. Returns null when nothing usable is there.
String? parseInviteToken(String raw) {
  var s = raw.trim();
  if (s.isEmpty) return null;
  final m = _tokenParam.firstMatch(s);
  if (m != null) {
    try {
      s = Uri.decodeQueryComponent(m.group(1)!);
    } on ArgumentError {
      return null;
    }
  }
  s = s.replaceAll(RegExp(r'\s'), '').toLowerCase();
  if (_hex32Pattern.hasMatch(s)) {
    s = '${s.substring(0, 8)}-${s.substring(8, 12)}-${s.substring(12, 16)}-${s.substring(16, 20)}-${s.substring(20)}';
  }
  return _uuidPattern.hasMatch(s) ? s : null;
}

enum InviteKind { resident, staff }

/// Which form an invite's role needs. Null for a role the app does not know.
InviteKind? inviteKindFor(String role) => switch (role) {
      'RESIDENT' => InviteKind.resident,
      'ADMIN' || 'ACCOUNTANT' || 'AUDITOR' => InviteKind.staff,
      _ => null,
    };

/// Plain text for a failed invite lookup. The server answers 404 for an unknown code
/// and 400 for one that is used or expired.
String inviteLookupError(ApiError e) => switch (e.status) {
      404 => 'We could not find that invite code. Check it with your society admin.',
      400 => 'This invite has expired or was already used. Ask your society admin for a new one.',
      _ => e.message,
    };

/// Plain text for a failed registration submit. The server rejects a stale code with 400 and
/// a taken email with 409; the society endpoint fails with a bare 500 when the admin email
/// is already in use (it does not check first).
String registrationError(ApiError e, {bool society = false}) {
  final msg = e.message.toLowerCase();
  if (e.status == 400 && msg.contains('another email')) return e.message;
  if (e.status == 400 && msg.contains('invite')) {
    if (msg.contains('expired')) return 'This invite has expired. Ask your society admin for a new one.';
    if (msg.contains('used')) return 'This invite was already used. Ask your society admin for a new one.';
    return 'This invite code is not valid any more. Ask your society admin for a new one.';
  }
  if (e.status == 409 && msg.contains('society')) {
    return '${e.message}. Ask that society\'s admin for an invite instead.';
  }
  if (e.status == 409) return '${e.message}. Sign in instead, or use a different email.';
  if (society && e.status != null && e.status! >= 500) {
    return 'The server could not finish registration. This happens when the admin email already has '
        'an account. Try a different email, or try again later.';
  }
  return e.message;
}

/// What the resident sees about the location check of an account that is already active
/// (thresholds are the server's defaults: green 500 m, yellow 1000 m). A pending account shows
/// [approvalWaitMessage] instead.
String? locationMatchMessage(String? match) => switch (match) {
      'GREEN' => 'Your location matches the society address.',
      'YELLOW' => 'Your location was a little away from the society address (within about 1 km). '
          'Your admin can see this.',
      'RED' => 'Your location was more than about 1 km from the society address. '
          'Your admin can see this and may check with you.',
      _ => null,
    };

/// Shown after registering when the server answered PENDING_APPROVAL (FT5).
String approvalWaitMessage({bool society = false, bool staff = false}) => staff
    ? 'Your account is waiting for approval: an admin of the society approves every staff account. '
        'They have been told. We will email you when it is approved; you can sign in after that.'
    : society
    ? 'Your society is waiting for approval because its location was missing or not accurate enough. '
        'We will email you when it is approved; you can sign in after that.'
    : 'Your account is waiting for approval because the location check did not pass (no location, '
        'a weak GPS fix, or too far from the society). Your society admin has been told. '
        'We will email you when it is approved; you can sign in after that.';
