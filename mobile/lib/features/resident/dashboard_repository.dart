import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/providers.dart';

/// Numbers on the resident home screen. [totalUnpaidAmount] is paise.
class ResidentDashboard {
  const ResidentDashboard({
    required this.totalUnpaidAmount,
    required this.pendingComplaints,
    required this.upcomingMeetings,
    required this.unreadNotices,
  });

  final int totalUnpaidAmount;
  final int pendingComplaints;
  final int upcomingMeetings;
  final int unreadNotices;

  /// Throws [FormatException] when a field is missing or not a number, so a
  /// broken response is never shown as "nothing due".
  factory ResidentDashboard.fromJson(Map<String, dynamic> json) {
    int field(String key) {
      final v = json[key];
      if (v is num) return v.toInt();
      throw FormatException('Missing or invalid "$key"');
    }

    return ResidentDashboard(
      totalUnpaidAmount: field('totalUnpaidAmount'),
      pendingComplaints: field('pendingComplaints'),
      upcomingMeetings: field('upcomingMeetings'),
      unreadNotices: field('unreadNotices'),
    );
  }
}

abstract class DashboardRepository {
  Future<ResidentDashboard> resident();
}

class DioDashboardRepository implements DashboardRepository {
  DioDashboardRepository(this._dio);
  final Dio _dio;

  @override
  Future<ResidentDashboard> resident() async {
    try {
      final res = await _dio.get<Map<String, dynamic>>('/dashboard/resident');
      return ResidentDashboard.fromJson(res.data!);
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }
}

final dashboardRepositoryProvider =
    Provider<DashboardRepository>((ref) => DioDashboardRepository(ref.watch(apiClientProvider).dio));

final residentDashboardProvider =
    FutureProvider.autoDispose<ResidentDashboard>((ref) => ref.watch(dashboardRepositoryProvider).resident());
