import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

/// One month of the collection trend (DS4). Amounts are paise.
class TrendPoint {
  const TrendPoint(this.month, this.expectedPaise, this.collectedPaise);
  final DateTime month;
  final int expectedPaise;
  final int collectedPaise;

  factory TrendPoint.fromJson(Map<String, dynamic> j) =>
      TrendPoint(DateTime.parse(jsonStr(j, 'month')), jsonInt(j, 'expectedPaise'), jsonInt(j, 'collectedPaise'));
}

/// Overdue money by days past the due date (DS4). Amounts are paise.
class Ageing {
  const Ageing(this.days0to30, this.days31to60, this.days61to90, this.days90plus);
  final int days0to30;
  final int days31to60;
  final int days61to90;
  final int days90plus;

  static const empty = Ageing(0, 0, 0, 0);
  int get total => days0to30 + days31to60 + days61to90 + days90plus;
  List<(String, int)> get buckets =>
      [('0-30 days', days0to30), ('31-60 days', days31to60), ('61-90 days', days61to90), ('90+ days', days90plus)];

  factory Ageing.fromJson(Map<String, dynamic> j) => Ageing(
      jsonInt(j, 'days0to30'), jsonInt(j, 'days31to60'), jsonInt(j, 'days61to90'), jsonInt(j, 'days90plus'));
}

/// The admin home screen. Amounts are paise.
class AdminDashboard {
  const AdminDashboard({
    required this.totalFlats,
    required this.activeResidents,
    required this.openComplaints,
    required this.totalOverdueAmount,
    required this.pendingApprovalCount,
    this.monthBilledPaise = 0,
    this.monthCollectedPaise = 0,
    this.flatsBehind = 0,
    this.collectionTrend = const [],
    this.ageing = Ageing.empty,
    this.expensesThisMonthPaise = 0,
    this.expensesLastMonthPaise = 0,
    this.monthlyBudgetPaise,
    this.billsNotGenerated = 0,
    this.unassignedComplaints = 0,
    this.flaggedPayments = 0,
    this.submittedPayments = 0,
  });

  final int totalFlats;
  final int activeResidents;
  final int openComplaints;
  final int totalOverdueAmount;
  final int pendingApprovalCount;

  // DS4: additive; an older server leaves them at their defaults.
  final int monthBilledPaise;
  final int monthCollectedPaise;
  final int flatsBehind;
  final List<TrendPoint> collectionTrend;
  final Ageing ageing;
  final int expensesThisMonthPaise;
  final int expensesLastMonthPaise;
  final int? monthlyBudgetPaise;
  final int billsNotGenerated;
  final int unassignedComplaints;
  final int flaggedPayments;
  final int submittedPayments; // UTRs waiting for confirmation (B2)

  /// Share of this month's bills already paid, 0..1, or null when nothing is billed yet.
  double? get collectedShare => monthBilledPaise <= 0 ? null : (monthCollectedPaise / monthBilledPaise).clamp(0, 1);

  int get pendingActionCount =>
      billsNotGenerated + unassignedComplaints + submittedPayments + flaggedPayments + pendingApprovalCount;

  factory AdminDashboard.fromJson(Map<String, dynamic> j) {
    int optional(String key) => j[key] is num ? (j[key] as num).toInt() : 0;
    final trend = j['collectionTrend'];
    final ageing = j['ageing'];
    return AdminDashboard(
      totalFlats: jsonInt(j, 'totalFlats'),
      activeResidents: jsonInt(j, 'activeResidents'),
      openComplaints: jsonInt(j, 'openComplaints'),
      totalOverdueAmount: jsonInt(j, 'totalOverdueAmount'),
      pendingApprovalCount: jsonInt(j, 'pendingApprovalCount'),
      monthBilledPaise: optional('monthBilledPaise'),
      monthCollectedPaise: optional('monthCollectedPaise'),
      flatsBehind: optional('flatsBehind'),
      collectionTrend: trend is List
          ? [for (final t in trend.whereType<Map<String, dynamic>>()) TrendPoint.fromJson(t)]
          : const [],
      ageing: ageing is Map<String, dynamic> ? Ageing.fromJson(ageing) : Ageing.empty,
      expensesThisMonthPaise: optional('expensesThisMonthPaise'),
      expensesLastMonthPaise: optional('expensesLastMonthPaise'),
      monthlyBudgetPaise: j['monthlyBudgetPaise'] is num ? (j['monthlyBudgetPaise'] as num).toInt() : null,
      billsNotGenerated: optional('billsNotGenerated'),
      unassignedComplaints: optional('unassignedComplaints'),
      flaggedPayments: optional('flaggedPayments'),
      submittedPayments: optional('submittedPayments'),
    );
  }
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
