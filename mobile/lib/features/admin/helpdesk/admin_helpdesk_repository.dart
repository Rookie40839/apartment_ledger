import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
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

abstract class AdminHelpdeskRepository {
  Future<List<Assignee>> assignees();
  /// Passing a null [adminId] unassigns the complaint.
  Future<void> assign(String id, String? adminId);
  Future<List<Complaint>> complaints();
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
  Future<void> assign(String id, String? adminId) =>
      _run(() => _dio.post<void>('$_base/complaints/$id/assign', data: {'adminId': adminId}));

  @override
  Future<List<Complaint>> complaints() => _list('/complaints', Complaint.fromJson);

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

final adminComplaintsProvider =
    FutureProvider.autoDispose<List<Complaint>>((ref) => ref.watch(adminHelpdeskRepositoryProvider).complaints());
final adminAssigneesProvider =
    FutureProvider.autoDispose<List<Assignee>>((ref) => ref.watch(adminHelpdeskRepositoryProvider).assignees());
final adminTimelineProvider = FutureProvider.autoDispose.family<List<TimelineEntry>, String>(
    (ref, id) => ref.watch(adminHelpdeskRepositoryProvider).timeline(id));
final adminAttachmentsProvider = FutureProvider.autoDispose.family<List<ComplaintAttachment>, String>(
    (ref, id) => ref.watch(adminHelpdeskRepositoryProvider).attachments(id));
