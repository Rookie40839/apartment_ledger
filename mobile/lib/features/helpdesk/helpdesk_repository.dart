import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

class ComplaintCategory {
  const ComplaintCategory({required this.id, required this.name, this.active = true});
  final String id;
  final String name;

  /// Residents are only offered active ones; admins see them all.
  final bool active;

  factory ComplaintCategory.fromJson(Map<String, dynamic> j) =>
      ComplaintCategory(id: jsonStr(j, 'id'), name: jsonStr(j, 'name'), active: j['active'] != false);
}

class Complaint {
  const Complaint({
    required this.id,
    required this.title,
    required this.description,
    required this.status,
    required this.createdAt,
    this.ticketId,
    this.resolvedAt,
    this.resolutionNotes,
    this.aptCode,
    this.assignedTo,
    this.categoryId,
  });

  final String id;
  final String? ticketId;
  final String title;
  final String description;
  final String status; // OPEN, IN_PROGRESS, RESOLVED, CLOSED
  final DateTime createdAt;
  final DateTime? resolvedAt;
  final String? resolutionNotes;
  final String? aptCode; // flat code, present on the admin list
  final String? assignedTo; // id of the admin working on it, if any
  final String? categoryId; // shown as the category's name where the categories are loaded

  factory Complaint.fromJson(Map<String, dynamic> j) {
    final created = DateTime.tryParse(jsonStr(j, 'createdAt'));
    if (created == null) throw const FormatException('Invalid "createdAt"');
    final resolved = jsonStrOrNull(j, 'resolvedAt');
    return Complaint(
      id: jsonStr(j, 'id'),
      ticketId: jsonStrOrNull(j, 'ticketId'),
      title: jsonStr(j, 'title'),
      description: jsonStrOrNull(j, 'description') ?? '',
      status: jsonStr(j, 'status'),
      createdAt: created,
      resolvedAt: resolved == null ? null : DateTime.tryParse(resolved),
      resolutionNotes: jsonStrOrNull(j, 'resolutionNotes'),
      aptCode: jsonStrOrNull(j, 'aptCode'),
      assignedTo: jsonStrOrNull(j, 'assignedTo'),
      categoryId: jsonStrOrNull(j, 'categoryId'),
    );
  }
}

/// Mirrors the server rule: only a resolved or closed complaint, and only
/// until 7 days after it was resolved. The server still has the final say.
bool canReopen(Complaint c, DateTime now) {
  if (c.status != 'RESOLVED' && c.status != 'CLOSED') return false;
  final resolved = c.resolvedAt;
  if (resolved == null) return false;
  return !resolved.isBefore(now.subtract(const Duration(days: 7)));
}

class TimelineEntry {
  const TimelineEntry({
    required this.action,
    required this.actorType,
    required this.createdAt,
    this.oldStatus,
    this.newStatus,
    this.note,
  });

  final String action; // COMMENT, STATUS_CHANGE, ASSIGNMENT, ...
  final String actorType; // RESIDENT, ADMIN, ...
  final DateTime? createdAt;
  final String? oldStatus;
  final String? newStatus;
  final String? note;

  factory TimelineEntry.fromJson(Map<String, dynamic> j) {
    final at = jsonStrOrNull(j, 'createdAt');
    return TimelineEntry(
      action: jsonStr(j, 'action'),
      actorType: jsonStrOrNull(j, 'actorType') ?? '',
      createdAt: at == null ? null : DateTime.tryParse(at),
      oldStatus: jsonStrOrNull(j, 'oldStatus'),
      newStatus: jsonStrOrNull(j, 'newStatus'),
      note: jsonStrOrNull(j, 'note'),
    );
  }
}

class ComplaintAttachment {
  const ComplaintAttachment({required this.fileName, required this.url});
  final String fileName;
  final String url; // short-lived download link

  factory ComplaintAttachment.fromJson(Map<String, dynamic> j) =>
      ComplaintAttachment(fileName: jsonStr(j, 'fileName'), url: jsonStr(j, 'url'));
}

class UploadTarget {
  const UploadTarget({required this.url, required this.s3Key});
  final String url;
  final String s3Key;
}

abstract class HelpdeskRepository {
  Future<List<ComplaintCategory>> categories();
  Future<List<Complaint>> complaints();
  Future<List<TimelineEntry>> timeline(String complaintId);
  Future<List<ComplaintAttachment>> attachments(String complaintId);
  Future<UploadTarget> uploadTarget(String fileName, String contentType, int sizeBytes);
  Future<void> create({
    required String categoryId,
    required String title,
    required String description,
    required List<String> attachmentKeys,
  });
  Future<void> comment(String complaintId, String text);
  Future<void> reopen(String complaintId, String note);
}

class DioHelpdeskRepository implements HelpdeskRepository {
  DioHelpdeskRepository(this._dio);
  final Dio _dio;
  static const _base = '/resident/helpdesk';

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
  Future<List<ComplaintCategory>> categories() => _list('/categories', ComplaintCategory.fromJson);

  @override
  Future<List<Complaint>> complaints() => _list('/complaints', Complaint.fromJson);

  @override
  Future<List<TimelineEntry>> timeline(String id) => _list('/complaints/$id/timeline', TimelineEntry.fromJson);

  @override
  Future<List<ComplaintAttachment>> attachments(String id) =>
      _list('/complaints/$id/attachments', ComplaintAttachment.fromJson);

  @override
  Future<UploadTarget> uploadTarget(String fileName, String contentType, int sizeBytes) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>(
          '$_base/attachments/upload-url',
          queryParameters: {'fileName': fileName, 'contentType': contentType, 'sizeBytes': sizeBytes},
        );
        return UploadTarget(url: jsonStr(res.data!, 'url'), s3Key: jsonStr(res.data!, 's3Key'));
      });

  @override
  Future<void> create({
    required String categoryId,
    required String title,
    required String description,
    required List<String> attachmentKeys,
  }) =>
      _run(() => _dio.post<void>('$_base/complaints', data: {
            'categoryId': categoryId,
            'title': title,
            'description': description,
            'attachmentKeys': attachmentKeys,
          }));

  @override
  Future<void> comment(String id, String text) =>
      _run(() => _dio.post<void>('$_base/complaints/$id/comment', data: {'comment': text}));

  @override
  Future<void> reopen(String id, String note) =>
      _run(() => _dio.post<void>('$_base/complaints/$id/reopen', data: {'note': note}));
}

final helpdeskRepositoryProvider =
    Provider<HelpdeskRepository>((ref) => DioHelpdeskRepository(ref.watch(apiClientProvider).dio));

final complaintsProvider =
    FutureProvider.autoDispose<List<Complaint>>((ref) => ref.watch(helpdeskRepositoryProvider).complaints());
final categoriesProvider = FutureProvider.autoDispose<List<ComplaintCategory>>(
    (ref) => ref.watch(helpdeskRepositoryProvider).categories());
final timelineProvider = FutureProvider.autoDispose.family<List<TimelineEntry>, String>(
    (ref, id) => ref.watch(helpdeskRepositoryProvider).timeline(id));
final attachmentsProvider = FutureProvider.autoDispose.family<List<ComplaintAttachment>, String>(
    (ref, id) => ref.watch(helpdeskRepositoryProvider).attachments(id));
