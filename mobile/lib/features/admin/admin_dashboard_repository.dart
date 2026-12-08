import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

/// Numbers on the admin home screen. [totalOverdueAmount] is paise.
class AdminDashboard {
  const AdminDashboard({
    required this.totalFlats,
    required this.activeResidents,
    required this.openComplaints,
    required this.totalOverdueAmount,
    required this.pendingApprovalCount,
  });

  final int totalFlats;
  final int activeResidents;
  final int openComplaints;
  final int totalOverdueAmount;
  final int pendingApprovalCount;

  factory AdminDashboard.fromJson(Map<String, dynamic> j) => AdminDashboard(
        totalFlats: jsonInt(j, 'totalFlats'),
        activeResidents: jsonInt(j, 'activeResidents'),
        openComplaints: jsonInt(j, 'openComplaints'),
        totalOverdueAmount: jsonInt(j, 'totalOverdueAmount'),
        pendingApprovalCount: jsonInt(j, 'pendingApprovalCount'),
      );
}

abstract class AdminDashboardRepository {
  Future<AdminDashboard> load();
}

class DioAdminDashboardRepository implements AdminDashboardRepository {
  DioAdminDashboardRepository(this._dio);
  final Dio _dio;

  @override
  Future<AdminDashboard> load() async {
    try {
      final res = await _dio.get<Map<String, dynamic>>('/dashboard/admin');
      return AdminDashboard.fromJson(res.data!);
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }
}

final adminDashboardRepositoryProvider =
    Provider<AdminDashboardRepository>((ref) => DioAdminDashboardRepository(ref.watch(apiClientProvider).dio));

final adminDashboardProvider =
    FutureProvider.autoDispose<AdminDashboard>((ref) => ref.watch(adminDashboardRepositoryProvider).load());
