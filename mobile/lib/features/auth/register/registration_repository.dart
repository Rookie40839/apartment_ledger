import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_client.dart';
import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/providers.dart';

class InviteInfo {
  const InviteInfo({required this.role, this.societyName, this.flatNumber, this.maskedEmail});
  final String role;
  final String? societyName;
  final String? flatNumber;

  /// W6: the invited address as a***@gmail.com. Only it can register, so the form shows it locked.
  final String? maskedEmail;

  factory InviteInfo.fromJson(Map<String, dynamic> j) => InviteInfo(
        role: jsonStr(j, 'role'),
        societyName: jsonStrOrNull(j, 'societyName'),
        flatNumber: jsonStrOrNull(j, 'flatNumber'),
        maskedEmail: jsonStrOrNull(j, 'maskedEmail'),
      );
}

/// A location for the server. [accuracyM] is null when the user typed the coordinates.
class GeoPoint {
  const GeoPoint(this.lat, this.lng, {this.accuracyM});
  final double lat;
  final double lng;
  final double? accuracyM;

  bool get manual => accuracyM == null;

  Map<String, dynamic> toJson() => {
        'lat': lat,
        'lng': lng,
        'locationAccuracyM': accuracyM?.round(),
      };
}

/// The server's account status after registering. PENDING_APPROVAL means an approver must let the
/// account in before it can sign in: the location check did not pass, or it is a staff account.
const pendingApproval = 'PENDING_APPROVAL';

class SocietyRegistered {
  const SocietyRegistered({required this.societyName, required this.adminEmail, this.aptCodePrefix, this.status});
  final String societyName;
  final String adminEmail;
  final String? aptCodePrefix;
  final String? status;

  bool get pending => status == pendingApproval;

  factory SocietyRegistered.fromJson(Map<String, dynamic> j) => SocietyRegistered(
        societyName: jsonStr(j, 'societyName'),
        adminEmail: jsonStr(j, 'adminEmail'),
        aptCodePrefix: jsonStrOrNull(j, 'aptCodePrefix'),
        status: jsonStrOrNull(j, 'status'),
      );
}

class AdminRegistered {
  const AdminRegistered({this.status, this.email});
  final String? status;
  final String? email;

  bool get pending => status == pendingApproval;

  factory AdminRegistered.fromJson(Map<String, dynamic> j) =>
      AdminRegistered(status: jsonStrOrNull(j, 'status'), email: jsonStrOrNull(j, 'email'));
}

class ResidentRegistered {
  const ResidentRegistered({required this.email, this.aptCode, this.locationMatch, this.status});
  final String email;
  final String? aptCode;
  final String? locationMatch;
  final String? status;

  bool get pending => status == pendingApproval;

  factory ResidentRegistered.fromJson(Map<String, dynamic> j) => ResidentRegistered(
        email: jsonStr(j, 'email'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        locationMatch: jsonStrOrNull(j, 'locationMatch'),
        status: jsonStrOrNull(j, 'status'),
      );
}

/// The public registration endpoints. Failures surface as [ApiError].
/// Bodies carry passwords and invite codes: nothing here logs them.
abstract class RegistrationRepository {
  Future<InviteInfo> inviteInfo(String token);
  Future<SocietyRegistered> registerSociety(Map<String, dynamic> body);
  Future<AdminRegistered> registerAdmin(Map<String, dynamic> body);
  Future<ResidentRegistered> registerResident(Map<String, dynamic> body);

  /// Emails a REGISTRATION code to [email].
  Future<void> sendEmailCode(String email);

  /// Exchanges the emailed code for the token registration must carry as emailVerificationToken.
  Future<String> verifyEmailCode(String email, String code);

  /// W6: the same two steps for an invite. The server knows the full address; the app only the masked one.
  Future<void> sendInviteCode(String inviteToken);
  Future<String> verifyInviteCode(String inviteToken, String code);
}

class DioRegistrationRepository implements RegistrationRepository {
  DioRegistrationRepository(this._client);
  final ApiClient _client;

  Future<Map<String, dynamic>> _post(String path, Map<String, dynamic> body) async {
    try {
      final res = await _client.dio.post<Map<String, dynamic>>(path, data: body, options: ApiClient.noAuth);
      return res.data ?? const {};
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    }
  }

  @override
  Future<InviteInfo> inviteInfo(String token) async {
    try {
      final res = await _client.dio.get<Map<String, dynamic>>(
        '/invite/${Uri.encodeComponent(token)}/info',
        options: ApiClient.noAuth,
      );
      return InviteInfo.fromJson(res.data!);
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    }
  }

  @override
  Future<SocietyRegistered> registerSociety(Map<String, dynamic> body) async =>
      SocietyRegistered.fromJson(await _post('/societies/register', body));

  @override
  Future<AdminRegistered> registerAdmin(Map<String, dynamic> body) async =>
      AdminRegistered.fromJson(await _post('/admin/register', body));

  @override
  Future<ResidentRegistered> registerResident(Map<String, dynamic> body) async =>
      ResidentRegistered.fromJson(await _post('/residents/register', body));

  @override
  Future<void> sendEmailCode(String email) =>
      _post('/auth/otp/send', {'identifier': email, 'purpose': 'REGISTRATION'});

  @override
  Future<String> verifyEmailCode(String email, String code) async =>
      _proof(await _post('/auth/otp/verify', {'identifier': email, 'purpose': 'REGISTRATION', 'otp': code}));

  @override
  Future<void> sendInviteCode(String inviteToken) =>
      _post('/invite/${Uri.encodeComponent(inviteToken)}/email-code', const {});

  @override
  Future<String> verifyInviteCode(String inviteToken, String code) async =>
      _proof(await _post('/invite/${Uri.encodeComponent(inviteToken)}/email-code/verify', {'otp': code}));

  static String _proof(Map<String, dynamic> res) {
    final token = res['verificationToken'];
    if (token is! String || token.isEmpty) {
      throw const ApiError('The server did not confirm the email. Please try again.');
    }
    return token;
  }
}

final registrationRepositoryProvider =
    Provider<RegistrationRepository>((ref) => DioRegistrationRepository(ref.watch(apiClientProvider)));
