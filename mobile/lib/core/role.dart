/// Roles the backend can put in a token. Anything else is rejected at login.
enum AppRole {
  resident,
  admin,
  accountant,
  auditor,
  superAdmin;

  /// Accepts "RESIDENT", "resident", "ROLE_ADMIN", "SUPER_ADMIN". Null when unknown.
  static AppRole? parse(String? raw) {
    if (raw == null) return null;
    var v = raw.trim().toUpperCase();
    if (v.startsWith('ROLE_')) v = v.substring(5);
    switch (v) {
      case 'RESIDENT':
        return AppRole.resident;
      case 'ADMIN':
        return AppRole.admin;
      case 'ACCOUNTANT':
        return AppRole.accountant;
      case 'AUDITOR':
        return AppRole.auditor;
      case 'SUPER_ADMIN':
        return AppRole.superAdmin;
    }
    return null;
  }

  /// Auditors can read everything and change nothing.
  bool get canWrite => this != AppRole.auditor;

  /// Only admins post notices, schedule meetings and manage documents; the server
  /// refuses accountants and auditors, so the app does not offer them.
  bool get canManageCommunity => this == AppRole.admin || this == AppRole.superAdmin;

  /// Matches `POST /bills/{id}/write-off` and its reverse (W4): SUPER_ADMIN and ADMIN only.
  bool get canWriteOff => this == AppRole.admin || this == AppRole.superAdmin;

  /// Matches `/admin/approvals` (FT5): SUPER_ADMIN and ADMIN only.
  bool get canApproveRegistrations => this == AppRole.admin || this == AppRole.superAdmin;

  /// Matches `POST /bills/special` (FT2): SUPER_ADMIN, ADMIN and ACCOUNTANT.
  bool get canAddSpecialCharge => isStaff && canWrite;

  /// Matches `POST /admin/settings/billing`: SUPER_ADMIN, ADMIN and ACCOUNTANT may save.
  bool get canEditBillingSettings => isStaff && canWrite;

  /// Matches `PUT /admin/settings/payment-details` (B2): SUPER_ADMIN and ADMIN only.
  bool get canEditPaymentDetails => this == AppRole.admin || this == AppRole.superAdmin;

  /// Everyone except residents works in the admin area.
  bool get isStaff => this != AppRole.resident;

  String get homePath => isStaff ? '/admin' : '/resident';
}
