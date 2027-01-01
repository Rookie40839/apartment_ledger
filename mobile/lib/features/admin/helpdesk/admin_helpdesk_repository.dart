import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/paging.dart';
import '../../../core/providers.dart';
import '../../helpdesk/helpdesk_repository.dart';

/// Statuses an admin may move a complaint to, given its current status.
/// Mirrors ComplaintService.ALLOWED_TRANSITIONS on the server; anything else is refused with 400.
/// A closed complaint can only be reopened by its resident (within 7 days), so admins get nothing.
List<(String, String)> nextStatuses(String current) => switch (current) {
      'OPEN' => const [('IN_PROGRESS', 'Start work'), ('CLOSED', 'Close')],
      'IN_PROGRESS' => const [('RESOLVED', 'Mark resolved'), ('OPEN', 'Back to open')],
      'RESOLVED' => const [('CLOSED', 'Close'), ('OPEN', 'Reopen')],
      _ => const [],
    };

/// Resolving needs a resolution note; closing a complaint nobody worked on needs a reason (the
/// server refuses OPEN -> CLOSED without one).
bool statusNeedsNote(String from, String to) => to == 'RESOLVED' || (from == 'OPEN' && to == 'CLOSED');

/// An admin a complaint can be assigned to.
class Assignee {
  const Assignee({required this.id, required this.fullName, required this.role});
  final String id;
  final String fullName;
  final String role;

  factory Assignee.fromJson(Map<String, dynamic> j) =>
      Assignee(id: jsonStr(j, 'id'), fullName: jsonStr(j, 'fullName'), role: jsonStr(j, 'role'));
}

/// DS4 (ADM-09): GET /admin/helpdesk/analytics. [openByCategory] is keyed by category id.
class HelpdeskAnalytics {
  const HelpdeskAnalytics({
    required this.total,
    required this.open,
    required this.resolved,
    required this.closed,
    required this.openByCategory,
    this.inProgress = 0,
    this.averageResolutionHours,
  });
  final int total;
  final int open;
  final int inProgress;
  final int resolved;
  final int closed;
  final Map<String, int> openByCategory;
  final double? averageResolutionHours;

  factory HelpdeskAnalytics.fromJson(Map<String, dynamic> j) {
    final byCat = j['openComplaintsByCategory'];
    final avg = j['averageResolutionTimeHours'];
    return HelpdeskAnalytics(
      total: jsonInt(j, 'totalComplaints'),
      open: jsonInt(j, 'openComplaints'),
      inProgress: jsonInt(j, 'inProgressComplaints'),
      resolved: jsonInt(j, 'resolvedComplaints'),
      closed: jsonInt(j, 'closedComplaints'),
      openByCategory: byCat is Map
          ? {for (final e in byCat.entries) if (e.value is num) e.key.toString(): (e.value as num).toInt()}
          : const {},
      averageResolutionHours: avg is num ? avg.toDouble() : null,
    );
  }
}

/// "3.5 days" or "6 hours"; null when nothing has been resolved yet.
String? resolutionLabel(double? hours) {
  if (hours == null) return null;
  if (hours >= 24) return '${(hours / 24).toStringAsFixed(1)} days';
  return '${hours.round()} hours';
}

/// [status] and [categoryId] are null for all of them; [search] is part of an apartment code.
typedef ComplaintQuery = ({String? status, String? categoryId, String search, int page});

abstract class AdminHelpdeskRepository {
  Future<List<Assignee>> assignees();
  Future<HelpdeskAnalytics> analytics();
  Future<List<ComplaintCategory>> categories();
  Future<void> addCategory(String name);
  Future<void> renameCategory(String id, String name);
  Future<void> setCategoryActive(String id, bool active);
  /// Passing a null [adminId] unassigns the complaint.
  Future<void> assign(String id, String? adminId);
  Future<PageOf<Complaint>> complaintPage(ComplaintQuery query);
  Future<Complaint> complaint(String id);
  Future<List<TimelineEntry>> timeline(String id);
  Future<List<ComplaintAttachment>> attachments(String id);
  Future<void> setStatus(String id, String status, String? note);
  Future<void> comment(String id, String text);
}

class DioAdminHelpdeskRepository implements AdminHelpdeskRepository {
  DioAdminHelpdeskRepository(this._dio);
  final Dio _dio;
  static const _base = '/admin/helpdesk';

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  Future<List<T>> _list<T>(String path, T Function(Map<String, dynamic>) parse) => _run(() async {
        final res = await _dio.get<List<dynamic>>('$_base$path');
        return [for (final item in res.data!) parse(item as Map<String, dynamic>)];
      });

  @override
  Future<List<Assignee>> assignees() => _list('/assignees', Assignee.fromJson);

  @override
  Future<HelpdeskAnalytics> analytics() => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/analytics');
        return HelpdeskAnalytics.fromJson(res.data!);
      });

  @override
  Future<List<ComplaintCategory>> categories() => _list('/categories', ComplaintCategory.fromJson);

  @override
  Future<void> addCategory(String name) => _run(() => _dio.post<void>('$_base/categories', data: {'name': name}));

  @override
  Future<void> renameCategory(String id, String name) =>
      _run(() => _dio.put<void>('$_base/categories/$id', data: {'name': name}));

  @override
  Future<void> setCategoryActive(String id, bool active) =>
      _run(() => _dio.post<void>('$_base/categories/$id/${active ? 'activate' : 'deactivate'}'));

  @override
  Future<void> assign(String id, String? adminId) =>
      _run(() => _dio.post<void>('$_base/complaints/$id/assign', data: {'adminId': adminId}));

  @override
  Future<PageOf<Complaint>> complaintPage(ComplaintQuery q) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/complaints/page', queryParameters: {
          if (q.status != null) 'status': q.status,
          if (q.categoryId != null) 'categoryId': q.categoryId,
          if (q.search.isNotEmpty) 'q': q.search,
          'page': q.page,
        });
        return PageOf.fromJson(res.data!, Complaint.fromJson);
      });

  @override
  Future<Complaint> complaint(String id) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/complaints/$id');
        return Complaint.fromJson(res.data!);
      });

  @override
  Future<List<TimelineEntry>> timeline(String id) => _list('/complaints/$id/timeline', TimelineEntry.fromJson);

  @override
  Future<List<ComplaintAttachment>> attachments(String id) =>
      _list('/complaints/$id/attachments', ComplaintAttachment.fromJson);

  @override
  Future<void> setStatus(String id, String status, String? note) =>
      _run(() => _dio.post<void>('$_base/complaints/$id/status', data: {'status': status, 'note': note}));

  @override
  Future<void> comment(String id, String text) =>
      _run(() => _dio.post<void>('$_base/complaints/$id/comment', data: {'comment': text}));
}

final adminHelpdeskRepositoryProvider =
    Provider<AdminHelpdeskRepository>((ref) => DioAdminHelpdeskRepository(ref.watch(apiClientProvider).dio));

final adminComplaintsProvider = FutureProvider.autoDispose.family<PageOf<Complaint>, ComplaintQuery>(
    (ref, query) => ref.watch(adminHelpdeskRepositoryProvider).complaintPage(query));
final adminComplaintProvider = FutureProvider.autoDispose
    .family<Complaint, String>((ref, id) => ref.watch(adminHelpdeskRepositoryProvider).complaint(id));
final adminAssigneesProvider =
    FutureProvider.autoDispose<List<Assignee>>((ref) => ref.watch(adminHelpdeskRepositoryProvider).assignees());
final adminTimelineProvider = FutureProvider.autoDispose.family<List<TimelineEntry>, String>(
    (ref, id) => ref.watch(adminHelpdeskRepositoryProvider).timeline(id));
final adminAttachmentsProvider = FutureProvider.autoDispose.family<List<ComplaintAttachment>, String>(
    (ref, id) => ref.watch(adminHelpdeskRepositoryProvider).attachments(id));

final helpdeskAnalyticsProvider =
    FutureProvider.autoDispose<HelpdeskAnalytics>((ref) => ref.watch(adminHelpdeskRepositoryProvider).analytics());
final adminComplaintCategoriesProvider = FutureProvider.autoDispose<List<ComplaintCategory>>(
    (ref) => ref.watch(adminHelpdeskRepositoryProvider).categories());
