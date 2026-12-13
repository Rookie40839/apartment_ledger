import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/providers.dart';

/// A resident or invited admin whose registration waits for approval (FT5).
class PendingRegistration {
  const PendingRegistration({
    required this.type,
    required this.id,
    required this.fullName,
    required this.email,
    this.mobile,
    this.role,
    this.aptCode,
    this.registeredAt,
    this.distanceM,
    this.accuracyM,
  });

  final String type; // RESIDENT or ADMIN
  final String id;
  final String fullName;
  final String email;
  final String? mobile;
  final String? role;
  final String? aptCode;
  final String? registeredAt;
  final int? distanceM; // null when no location was sent
  final int? accuracyM;

  factory PendingRegistration.fromJson(Map<String, dynamic> j) => PendingRegistration(
        type: jsonStr(j, 'type'),
        id: jsonStr(j, 'id'),
        fullName: jsonStr(j, 'fullName'),
        email: jsonStr(j, 'email'),
        mobile: jsonStrOrNull(j, 'mobile'),
        role: jsonStrOrNull(j, 'role'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        registeredAt: jsonStrOrNull(j, 'registeredAt'),
        distanceM: (j['distanceM'] as num?)?.toInt(),
        accuracyM: (j['accuracyM'] as num?)?.toInt(),
      );

  bool get isResident => type.toUpperCase() == 'RESIDENT';

  /// The path segment the approve and reject endpoints take.
  String get pathType => isResident ? 'resident' : 'admin';

  /// Why it is waiting, in words: how far away it was, how accurate, or that no location came.
  String get locationText {
    if (distanceM == null && accuracyM == null) return 'No location was sent';
    final parts = <String>[];
    if (distanceM != null) {
      parts.add(distanceM! >= 1000 ? '${(distanceM! / 1000).toStringAsFixed(1)} km from the society' : '$distanceM m from the society');
    }
    parts.add(accuracyM == null ? 'accuracy unknown' : 'accuracy ±$accuracyM m');
    return parts.join(', ');
  }
}

/// Checks a rejection reason before it is sent. Returns the error to show, or null.
String? rejectionReasonError(String reason) {
  final r = reason.trim();
  if (r.isEmpty) return 'Enter a reason. The person will see it in their email.';
  if (r.length > 500) return 'Keep the reason under 500 characters.';
  return null;
}

abstract class ApprovalsRepository {
  Future<List<PendingRegistration>> pending();
  Future<void> approve(PendingRegistration p);
  Future<void> reject(PendingRegistration p, String reason);
}

class DioApprovalsRepository implements ApprovalsRepository {
  DioApprovalsRepository(this._dio);
  final Dio _dio;

  Future<T> _call<T>(Future<T> Function() run) async {
    try {
      return await run();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    } on TypeError {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  @override
  Future<List<PendingRegistration>> pending() => _call(() async {
        final res = await _dio.get<List<dynamic>>('/admin/approvals');
        return [for (final j in res.data ?? const []) PendingRegistration.fromJson(j as Map<String, dynamic>)];
      });

  @override
  Future<void> approve(PendingRegistration p) =>
      _call(() => _dio.post<void>('/admin/approvals/${p.pathType}/${p.id}/approve'));

  @override
  Future<void> reject(PendingRegistration p, String reason) =>
      _call(() => _dio.post<void>('/admin/approvals/${p.pathType}/${p.id}/reject', data: {'reason': reason.trim()}));
}

final approvalsRepositoryProvider =
    Provider<ApprovalsRepository>((ref) => DioApprovalsRepository(ref.watch(apiClientProvider).dio));

final pendingApprovalsProvider =
    FutureProvider.autoDispose<List<PendingRegistration>>((ref) => ref.watch(approvalsRepositoryProvider).pending());
