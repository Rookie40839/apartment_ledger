import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/providers.dart';
import '../../helpdesk/helpdesk_repository.dart' show UploadTarget;

DateTime _time(Map<String, dynamic> j, String key) {
  final t = DateTime.tryParse(jsonStr(j, key));
  if (t == null) throw FormatException('Invalid "$key"');
  return t;
}

/// The society's billing config (`BillingConfig` entity on the server).
class BillingSettings {
  const BillingSettings({
    required this.maintenancePaise,
    required this.dueDay,
    required this.lateFeeType,
    this.lateFeeValue,
    this.lateFeeEffectiveFrom,
    this.id,
    this.message,
  });

  /// Null until the society saves settings for the first time; the server then
  /// returns an unsaved default, and bill generation refuses to run.
  final String? id;
  final int maintenancePaise;

  /// 1 to 28 (database check constraint).
  final int dueDay;

  /// FLAT or PERCENTAGE (database check constraint).
  final String lateFeeType;

  /// Paise when [lateFeeType] is FLAT. Basis points (hundredths of a percent) when
  /// PERCENTAGE, because the server's late fee job computes `base * value / 10000`.
  /// Null or 0 means no late fee is charged.
  final int? lateFeeValue;
  final DateTime? lateFeeEffectiveFrom;

  /// Only in the answer to a save: something the server decided, such as the late fee start date.
  final String? message;

  bool get saved => id != null;
  bool get isPercentage => lateFeeType == 'PERCENTAGE';

  factory BillingSettings.fromJson(Map<String, dynamic> j) {
    final fee = j['lateFeeValuePaise'];
    if (fee != null && fee is! num) throw const FormatException('Invalid "lateFeeValuePaise"');
    final from = jsonStrOrNull(j, 'lateFeeEffectiveFrom');
    return BillingSettings(
      id: jsonStrOrNull(j, 'id'),
      maintenancePaise: jsonInt(j, 'defaultMaintenancePaise'),
      dueDay: jsonInt(j, 'dueDayOfMonth'),
      lateFeeType: jsonStr(j, 'lateFeeType'),
      lateFeeValue: fee is num ? fee.toInt() : null,
      lateFeeEffectiveFrom: from == null ? null : _time(j, 'lateFeeEffectiveFrom'),
      message: jsonStrOrNull(j, 'message'),
    );
  }

  /// The POST body. societyId is left out: the server always uses the caller's society.
  Map<String, dynamic> toJson() => {
        'defaultMaintenancePaise': maintenancePaise,
        'dueDayOfMonth': dueDay,
        'lateFeeType': lateFeeType,
        'lateFeeValuePaise': lateFeeValue,
        'lateFeeEffectiveFrom':
            lateFeeEffectiveFrom == null ? null : DateFormat('yyyy-MM-dd').format(lateFeeEffectiveFrom!),
      };
}

/// Where residents pay the society (B2). An empty string means "not set".
class PaymentDetails {
  const PaymentDetails({
    this.payeeName = '',
    this.upiVpa = '',
    this.bankAccountName = '',
    this.bankAccountNumber = '',
    this.ifsc = '',
    this.bankName = '',
    this.upiQrS3Key = '',
    this.upiQrUrl,
    this.configured = false,
  });

  final String payeeName;
  final String upiVpa;
  final String bankAccountName;
  final String bankAccountNumber;
  final String ifsc;
  final String bankName;
  final String upiQrS3Key;
  final String? upiQrUrl; // short-lived link, read only

  /// The server's word on whether residents can pay: a UPI ID or a bank account is saved.
  final bool configured;

  factory PaymentDetails.fromJson(Map<String, dynamic> j) => PaymentDetails(
        payeeName: jsonStrOrNull(j, 'payeeName') ?? '',
        upiVpa: jsonStrOrNull(j, 'upiVpa') ?? '',
        bankAccountName: jsonStrOrNull(j, 'bankAccountName') ?? '',
        bankAccountNumber: jsonStrOrNull(j, 'bankAccountNumber') ?? '',
        ifsc: jsonStrOrNull(j, 'ifsc') ?? '',
        bankName: jsonStrOrNull(j, 'bankName') ?? '',
        upiQrS3Key: jsonStrOrNull(j, 'upiQrS3Key') ?? '',
        upiQrUrl: jsonStrOrNull(j, 'upiQrUrl'),
        configured: jsonBool(j, 'configured'),
      );

  /// The PUT body. It replaces every field, so all of them are always sent.
  Map<String, dynamic> toJson() => {
        'payeeName': payeeName,
        'upiVpa': upiVpa,
        'bankAccountName': bankAccountName,
        'bankAccountNumber': bankAccountNumber,
        'ifsc': ifsc,
        'bankName': bankName,
        'upiQrS3Key': upiQrS3Key,
      };
}

/// One row of the society's audit trail (`AuditLog` entity on the server).
class AuditEntry {
  const AuditEntry({
    required this.id,
    required this.module,
    required this.action,
    required this.actorType,
    required this.createdAt,
    this.actorRole,
    this.recordType,
    this.aptCode,
  });
  final String id;
  final String module; // e.g. COMMUNITY, HELPDESK
  final String action; // e.g. CREATE_NOTICE
  final String actorType; // RESIDENT, ADMIN or SYSTEM
  final String? actorRole; // the JWT role, e.g. ADMIN; null for SYSTEM
  final String? recordType;
  final String? aptCode;
  final DateTime createdAt;

  factory AuditEntry.fromJson(Map<String, dynamic> j) => AuditEntry(
        id: jsonStr(j, 'id'),
        module: jsonStr(j, 'module'),
        action: jsonStr(j, 'action'),
        actorType: jsonStr(j, 'actorType'),
        actorRole: jsonStrOrNull(j, 'actorRole'),
        recordType: jsonStrOrNull(j, 'recordType'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        createdAt: _time(j, 'createdAt'),
      );
}

/// DS4 (SYS-02): FT3's audit filters. Null means "any"; dates are inclusive IST days.
class AuditFilter {
  const AuditFilter({this.module, this.from, this.to});
  final String? module;
  final DateTime? from;
  final DateTime? to;

  static String _day(DateTime d) =>
      '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  Map<String, String> get query => {
        if (module != null) 'module': module!,
        if (from != null) 'from': _day(from!),
        if (to != null) 'to': _day(to!),
      };

  @override
  bool operator ==(Object other) =>
      other is AuditFilter && other.module == module && other.from == from && other.to == to;

  @override
  int get hashCode => Object.hash(module, from, to);
}

abstract class SettingsRepository {
  Future<BillingSettings> billingSettings();
  Future<BillingSettings> saveBillingSettings(BillingSettings settings);
  Future<List<AuditEntry>> auditLog([AuditFilter filter = const AuditFilter()]);
  Future<PaymentDetails> paymentDetails();
  Future<PaymentDetails> savePaymentDetails(PaymentDetails details);

  /// A short-lived link to upload the QR image to, and the key to save with the details.
  Future<UploadTarget> qrUploadTarget(String contentType, int sizeBytes);
}

class DioSettingsRepository implements SettingsRepository {
  DioSettingsRepository(this._dio);
  final Dio _dio;

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  @override
  Future<BillingSettings> billingSettings() => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('/admin/settings/billing');
        return BillingSettings.fromJson(res.data!);
      });

  @override
  Future<BillingSettings> saveBillingSettings(BillingSettings settings) => _run(() async {
        final res = await _dio.post<Map<String, dynamic>>('/admin/settings/billing', data: settings.toJson());
        return BillingSettings.fromJson(res.data!);
      });

  @override
  Future<PaymentDetails> paymentDetails() => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('/admin/settings/payment-details');
        return PaymentDetails.fromJson(res.data!);
      });

  @override
  Future<PaymentDetails> savePaymentDetails(PaymentDetails details) => _run(() async {
        final res = await _dio.put<Map<String, dynamic>>('/admin/settings/payment-details', data: details.toJson());
        return PaymentDetails.fromJson(res.data!);
      });

  @override
  Future<UploadTarget> qrUploadTarget(String contentType, int sizeBytes) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('/admin/settings/payment-details/qr-upload-url',
            queryParameters: {'contentType': contentType, 'sizeBytes': sizeBytes});
        return UploadTarget(url: jsonStr(res.data!, 'url'), s3Key: jsonStr(res.data!, 's3Key'));
      });

  /// Newest first: the server's first page (200 rows), narrowed by [filter].
  @override
  Future<List<AuditEntry>> auditLog([AuditFilter filter = const AuditFilter()]) => _run(() async {
        final res = await _dio.get<List<dynamic>>('/admin/audit', queryParameters: filter.query);
        return [for (final e in res.data!) AuditEntry.fromJson(e as Map<String, dynamic>)];
      });
}

final settingsRepositoryProvider =
    Provider<SettingsRepository>((ref) => DioSettingsRepository(ref.watch(apiClientProvider).dio));
final billingSettingsProvider =
    FutureProvider.autoDispose<BillingSettings>((ref) => ref.watch(settingsRepositoryProvider).billingSettings());
final adminPaymentDetailsProvider =
    FutureProvider.autoDispose<PaymentDetails>((ref) => ref.watch(settingsRepositoryProvider).paymentDetails());

/// For the warning on Home. Separate from [adminPaymentDetailsProvider] so the form always starts
/// from fresh values instead of what Home loaded earlier.
final societyCanBePaidProvider = FutureProvider.autoDispose<bool>(
    (ref) async => (await ref.watch(settingsRepositoryProvider).paymentDetails()).configured);
final auditLogProvider = FutureProvider.autoDispose.family<List<AuditEntry>, AuditFilter>(
    (ref, filter) => ref.watch(settingsRepositoryProvider).auditLog(filter));
