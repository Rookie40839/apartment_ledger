import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

/// The oldest overdue bill (DS3). Amounts are paise.
class OverdueBill {
  const OverdueBill({
    required this.billId,
    required this.billingMonth,
    required this.dueDate,
    required this.outstandingPaise,
    required this.daysOverdue,
  });

  final String billId;
  final DateTime billingMonth;
  final DateTime dueDate;
  final int outstandingPaise;
  final int daysOverdue;

  factory OverdueBill.fromJson(Map<String, dynamic> j) => OverdueBill(
        billId: jsonStr(j, 'billId'),
        billingMonth: DateTime.parse(jsonStr(j, 'billingMonth')),
        dueDate: DateTime.parse(jsonStr(j, 'dueDate')),
        outstandingPaise: jsonInt(j, 'outstandingPaise'),
        daysOverdue: jsonInt(j, 'daysOverdue'),
      );
}

/// The next meeting (DS3). [myRsvp] is ATTENDING, NOT_ATTENDING, MAYBE, or null when unanswered.
class NextMeeting {
  const NextMeeting({required this.id, required this.title, required this.scheduledAt, this.venue, this.myRsvp});

  final String id;
  final String title;
  final DateTime scheduledAt;
  final String? venue;
  final String? myRsvp;

  String get rsvpLabel => switch (myRsvp) {
        'ATTENDING' => 'You are attending',
        'NOT_ATTENDING' => 'You are not attending',
        'MAYBE' => 'You said maybe',
        _ => 'You have not replied',
      };

  factory NextMeeting.fromJson(Map<String, dynamic> j) => NextMeeting(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        scheduledAt: DateTime.parse(jsonStr(j, 'scheduledAt')).toLocal(),
        venue: jsonStrOrNull(j, 'venue'),
        myRsvp: jsonStrOrNull(j, 'myRsvp'),
      );
}

class NoticeSummary {
  const NoticeSummary({required this.id, required this.title, required this.urgent, required this.createdAt});

  final String id;
  final String title;
  final bool urgent;
  final DateTime createdAt;

  factory NoticeSummary.fromJson(Map<String, dynamic> j) => NoticeSummary(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        urgent: j['urgent'] == true,
        createdAt: DateTime.parse(jsonStr(j, 'createdAt')).toLocal(),
      );
}

/// The resident home screen. Amounts are paise.
class ResidentDashboard {
  const ResidentDashboard({
    required this.totalUnpaidAmount,
    required this.pendingComplaints,
    required this.upcomingMeetings,
    required this.unreadNotices,
    this.aptCode,
    this.flatLabel,
    this.overdueAmountPaise = 0,
    this.overdueBillCount = 0,
    this.oldestOverdueBill,
    this.nextMeeting,
    this.latestNotices = const [],
  });

  final int totalUnpaidAmount;
  final int pendingComplaints;
  final int upcomingMeetings;
  final int unreadNotices;

  // DS3: additive fields; an older server leaves them at their defaults.
  final String? aptCode;
  final String? flatLabel;
  final int overdueAmountPaise;
  final int overdueBillCount;
  final OverdueBill? oldestOverdueBill;
  final NextMeeting? nextMeeting;
  final List<NoticeSummary> latestNotices;

  /// Throws [FormatException] when one of the four original fields is missing or not a number,
  /// so a broken response is never shown as "nothing due".
  factory ResidentDashboard.fromJson(Map<String, dynamic> json) {
    int field(String key) {
      final v = json[key];
      if (v is num) return v.toInt();
      throw FormatException('Missing or invalid "$key"');
    }

    int optional(String key) => (json[key] is num) ? (json[key] as num).toInt() : 0;
    Map<String, dynamic>? obj(String key) => json[key] is Map<String, dynamic> ? json[key] as Map<String, dynamic> : null;
    final overdue = obj('oldestOverdueBill');
    final meeting = obj('nextMeeting');
    final notices = json['latestNotices'];

    return ResidentDashboard(
      totalUnpaidAmount: field('totalUnpaidAmount'),
      pendingComplaints: field('pendingComplaints'),
      upcomingMeetings: field('upcomingMeetings'),
      unreadNotices: field('unreadNotices'),
      aptCode: jsonStrOrNull(json, 'aptCode'),
      flatLabel: jsonStrOrNull(json, 'flatLabel'),
      overdueAmountPaise: optional('overdueAmountPaise'),
      overdueBillCount: optional('overdueBillCount'),
      oldestOverdueBill: overdue == null ? null : OverdueBill.fromJson(overdue),
      nextMeeting: meeting == null ? null : NextMeeting.fromJson(meeting),
      latestNotices: notices is List
          ? [for (final n in notices.whereType<Map<String, dynamic>>()) NoticeSummary.fromJson(n)]
          : const [],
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
