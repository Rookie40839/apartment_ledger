import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/providers.dart';

class FlatResident {
  const FlatResident({required this.id, required this.fullName, required this.status, this.email, this.aptCode});
  final String id;
  final String fullName;
  final String status;
  final String? email;
  final String? aptCode;

  bool get active => status == 'ACTIVE';

  factory FlatResident.fromJson(Map<String, dynamic> j) => FlatResident(
        id: jsonStr(j, 'id'),
        fullName: jsonStr(j, 'fullName'),
        status: jsonStrOrNull(j, 'status') ?? '',
        email: jsonStrOrNull(j, 'email'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
      );
}

class Flat {
  const Flat({required this.id, required this.flatNumber, required this.status, required this.residents, this.block, this.floor});
  final String id;
  final String flatNumber;
  final String status; // OCCUPIED, VACANT, PARTIAL
  final List<FlatResident> residents;
  final String? block;
  final int? floor;

  String get label => (block == null || block!.isEmpty) ? flatNumber : '$block-$flatNumber';

  factory Flat.fromJson(Map<String, dynamic> j) {
    final residents = j['residents'];
    final floor = j['floor'];
    return Flat(
      id: jsonStr(j, 'id'),
      flatNumber: jsonStr(j, 'flatNumber'),
      status: jsonStrOrNull(j, 'status') ?? 'VACANT',
      block: jsonStrOrNull(j, 'block'),
      floor: floor is num ? floor.toInt() : null,
      residents: residents is List
          ? [for (final r in residents) FlatResident.fromJson(r as Map<String, dynamic>)]
          : const [],
    );
  }
}

class Invite {
  const Invite({
    required this.id,
    required this.email,
    required this.targetRole,
    required this.used,
    this.flatNumber,
    this.rawToken,
    this.expiresAt,
  });
  final String id;
  final String email;
  final String targetRole;
  final bool used;
  final String? flatNumber;
  final String? rawToken; // only present right after creating
  final DateTime? expiresAt;

  bool expired(DateTime now) => expiresAt != null && expiresAt!.isBefore(now);

  factory Invite.fromJson(Map<String, dynamic> j) {
    final exp = jsonStrOrNull(j, 'expiresAt');
    return Invite(
      id: jsonStr(j, 'id'),
      email: jsonStr(j, 'email'),
      targetRole: jsonStr(j, 'targetRole'),
      used: jsonBool(j, 'used', alt: 'isUsed'),
      flatNumber: jsonStrOrNull(j, 'flatNumber'),
      rawToken: jsonStrOrNull(j, 'rawToken'),
      expiresAt: exp == null ? null : DateTime.tryParse(exp),
    );
  }
}

/// A flat's own monthly maintenance amount, used from [effectiveFrom]'s month instead of the society default.
class FlatBilling {
  const FlatBilling({required this.customAmountPaise, required this.effectiveFrom});
  final int customAmountPaise;
  final String effectiveFrom; // yyyy-MM-01

  factory FlatBilling.fromJson(Map<String, dynamic> j) =>
      FlatBilling(customAmountPaise: jsonInt(j, 'customAmountPaise'), effectiveFrom: jsonStr(j, 'effectiveFrom'));
}

/// The first day of [month] as the server expects it: bills are monthly, so effectiveFrom is always the 1st.
String firstOfMonth(DateTime month) =>
    '${month.year.toString().padLeft(4, '0')}-${month.month.toString().padLeft(2, '0')}-01';

abstract class PeopleRepository {
  Future<List<Flat>> flats();

  /// Null when the flat uses the society's default amount.
  Future<FlatBilling?> flatBilling(String flatId);
  Future<void> setFlatBilling(String flatId, {required int customAmountPaise, required String effectiveFrom});
  Future<void> clearFlatBilling(String flatId);
  Future<void> addFlat({required String flatNumber, String? block, int? floor});
  Future<void> setFlatStatus(Flat flat, String status);
  Future<void> deactivateResident(String flatId, String residentId);
  Future<List<Invite>> invites();
  Future<Invite> createInvite({required String email, required String role, String? flatId});
  Future<void> revokeInvite(String id);
}

class DioPeopleRepository implements PeopleRepository {
  DioPeopleRepository(this._dio);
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
  Future<List<Flat>> flats() => _run(() async {
        final res = await _dio.get<List<dynamic>>('/admin/flats');
        return [for (final f in res.data!) Flat.fromJson(f as Map<String, dynamic>)];
      });

  @override
  Future<FlatBilling?> flatBilling(String flatId) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('/admin/flats/$flatId/billing');
        // 204 No Content: the flat uses the society default.
        return res.statusCode == 204 || res.data == null ? null : FlatBilling.fromJson(res.data!);
      });

  @override
  Future<void> setFlatBilling(String flatId, {required int customAmountPaise, required String effectiveFrom}) =>
      _run(() => _dio.put<void>('/admin/flats/$flatId/billing',
          data: {'customAmountPaise': customAmountPaise, 'effectiveFrom': effectiveFrom}));

  @override
  Future<void> clearFlatBilling(String flatId) => _run(() => _dio.delete<void>('/admin/flats/$flatId/billing'));

  @override
  Future<void> addFlat({required String flatNumber, String? block, int? floor}) =>
      _run(() => _dio.post<void>('/admin/flats', data: {'flatNumber': flatNumber, 'block': block, 'floor': floor}));

  @override
  Future<void> setFlatStatus(Flat flat, String status) => _run(() =>
      _dio.put<void>('/admin/flats/${flat.id}', data: {'block': flat.block, 'floor': flat.floor, 'status': status}));

  @override
  Future<void> deactivateResident(String flatId, String residentId) =>
      _run(() => _dio.put<void>('/admin/flats/$flatId/residents/$residentId/deactivate'));

  @override
  Future<List<Invite>> invites() => _run(() async {
        final res = await _dio.get<List<dynamic>>('/admin/invites');
        return [for (final i in res.data!) Invite.fromJson(i as Map<String, dynamic>)];
      });

  @override
  Future<Invite> createInvite({required String email, required String role, String? flatId}) => _run(() async {
        final res = await _dio.post<Map<String, dynamic>>('/admin/invites',
            data: {'email': email, 'targetRole': role, 'flatId': flatId});
        return Invite.fromJson(res.data!);
      });

  @override
  Future<void> revokeInvite(String id) => _run(() => _dio.delete<void>('/admin/invites/$id'));
}

final peopleRepositoryProvider =
    Provider<PeopleRepository>((ref) => DioPeopleRepository(ref.watch(apiClientProvider).dio));
final flatsProvider = FutureProvider.autoDispose<List<Flat>>((ref) => ref.watch(peopleRepositoryProvider).flats());
final flatBillingProvider = FutureProvider.autoDispose.family<FlatBilling?, String>(
    (ref, flatId) => ref.watch(peopleRepositoryProvider).flatBilling(flatId));
final invitesProvider = FutureProvider.autoDispose<List<Invite>>((ref) => ref.watch(peopleRepositoryProvider).invites());
