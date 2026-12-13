import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

/// The signed-in user's own details, from GET /auth/me.
class Profile {
  const Profile({
    required this.role,
    required this.fullName,
    required this.email,
    this.mobile,
    this.aptCode,
    this.flatLabel,
    this.societyName,
  });

  final String role;
  final String fullName;
  final String email;
  final String? mobile;
  final String? aptCode; // residents only
  final String? flatLabel; // residents only, for example "A-101"
  final String? societyName;

  factory Profile.fromJson(Map<String, dynamic> j) => Profile(
        role: jsonStr(j, 'role'),
        fullName: jsonStr(j, 'fullName'),
        email: jsonStr(j, 'email'),
        mobile: jsonStrOrNull(j, 'mobile'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        flatLabel: jsonStrOrNull(j, 'flatLabel'),
        societyName: jsonStrOrNull(j, 'societyName'),
      );

  /// "SUPER_ADMIN" reads as "Super admin".
  String get roleLabel {
    final words = role.toLowerCase().split('_');
    final text = words.join(' ');
    return text.isEmpty ? role : text[0].toUpperCase() + text.substring(1);
  }

  /// Two letters for the avatar.
  String get initials {
    final parts = fullName.trim().split(RegExp(r'\s+')).where((p) => p.isNotEmpty).toList();
    if (parts.isEmpty) return '?';
    final first = parts.first[0];
    final last = parts.length > 1 ? parts.last[0] : '';
    return (first + last).toUpperCase();
  }
}

abstract class ProfileRepository {
  Future<Profile> me();
}

class DioProfileRepository implements ProfileRepository {
  DioProfileRepository(this._dio);
  final Dio _dio;

  @override
  Future<Profile> me() async {
    try {
      final res = await _dio.get<Map<String, dynamic>>('/auth/me');
      return Profile.fromJson(res.data!);
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }
}

final profileRepositoryProvider =
    Provider<ProfileRepository>((ref) => DioProfileRepository(ref.watch(apiClientProvider).dio));

final profileProvider = FutureProvider.autoDispose<Profile>((ref) => ref.watch(profileRepositoryProvider).me());
