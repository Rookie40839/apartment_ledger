import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';
import '../../core/storage_upload.dart';
import '../auth/session_provider.dart';
import '../helpdesk/attachment_uploader.dart' show contentTypeFor;

/// PDFs and photos, the types the server accepts for documents. Null means not supported.
String? documentContentTypeFor(String fileName) =>
    fileName.toLowerCase().endsWith('.pdf') ? 'application/pdf' : contentTypeFor(fileName);

class DocumentCategory {
  const DocumentCategory({required this.id, required this.name});
  final String id;
  final String name;

  factory DocumentCategory.fromJson(Map<String, dynamic> j) =>
      DocumentCategory(id: jsonStr(j, 'id'), name: jsonStr(j, 'name'));
}

class SocietyDocument {
  const SocietyDocument({
    required this.id,
    required this.title,
    required this.pinned,
    required this.archived,
    this.categoryId,
    this.description,
    this.fileName,
    this.uploadedAt,
  });
  final String id;
  final String title;
  final bool pinned;
  final bool archived;
  final String? categoryId;
  final String? description;
  final String? fileName;
  final DateTime? uploadedAt;

  factory SocietyDocument.fromJson(Map<String, dynamic> j) => SocietyDocument(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        pinned: jsonBool(j, 'pinned', alt: 'isPinned'),
        archived: jsonBool(j, 'archived', alt: 'isArchived'),
        categoryId: jsonStrOrNull(j, 'categoryId'),
        description: jsonStrOrNull(j, 'description'),
        fileName: jsonStrOrNull(j, 'fileName'),
        uploadedAt: DateTime.tryParse(jsonStrOrNull(j, 'uploadedAt') ?? ''),
      );
}

abstract class DocumentsRepository {
  Future<List<DocumentCategory>> categories();
  Future<List<SocietyDocument>> documents();
  Future<String> downloadUrl(String documentId);

  // Admin only
  Future<void> upload({
    required String categoryId,
    required String title,
    required String description,
    required String fileName,
    required String contentType,
    required Uint8List bytes,
  });
  Future<void> pin(String documentId, bool pin);
  Future<void> archive(String documentId, bool archive);
  Future<void> delete(String documentId);
}

/// Residents read from /resident/documents; admins use /operations/documents.
class DioDocumentsRepository implements DocumentsRepository {
  DioDocumentsRepository(this._dio, {required this.admin});
  final Dio _dio;
  final bool admin;

  String get _base => admin ? '/operations/documents' : '/resident/documents';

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
  Future<List<DocumentCategory>> categories() => _list('/categories', DocumentCategory.fromJson);

  @override
  Future<List<SocietyDocument>> documents() => _list('', SocietyDocument.fromJson);

  @override
  Future<String> downloadUrl(String id) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/$id/download');
        return jsonStr(res.data!, 'url');
      });

  @override
  Future<void> upload({
    required String categoryId,
    required String title,
    required String description,
    required String fileName,
    required String contentType,
    required Uint8List bytes,
  }) =>
      _run(() async {
        final target = await _dio.get<Map<String, dynamic>>('$_base/upload-url', queryParameters: {
          'fileName': fileName,
          'contentType': contentType,
          'sizeBytes': bytes.length,
        });
        await putToPresignedUrl(jsonStr(target.data!, 'url'), bytes, contentType);
        await _dio.post<void>(_base, data: {
          'categoryId': categoryId,
          'title': title,
          'description': description,
          's3Key': jsonStr(target.data!, 's3Key'),
          'fileName': fileName,
          'mimeType': contentType,
          'sizeBytes': bytes.length,
          'visibility': 'ALL',
        });
      });

  @override
  Future<void> pin(String id, bool pin) =>
      _run(() => _dio.post<void>('$_base/$id/pin', queryParameters: {'pin': pin}));

  @override
  Future<void> archive(String id, bool archive) =>
      _run(() => _dio.post<void>('$_base/$id/archive', queryParameters: {'archive': archive}));

  @override
  Future<void> delete(String id) => _run(() => _dio.delete<void>('$_base/$id'));
}

final documentsRepositoryProvider = Provider<DocumentsRepository>((ref) {
  final admin = ref.watch(sessionProvider).valueOrNull?.role.canManageCommunity ?? false;
  return DioDocumentsRepository(ref.watch(apiClientProvider).dio, admin: admin);
});

final documentCategoriesProvider = FutureProvider.autoDispose<List<DocumentCategory>>(
    (ref) => ref.watch(documentsRepositoryProvider).categories());
final documentsProvider = FutureProvider.autoDispose<List<SocietyDocument>>(
    (ref) => ref.watch(documentsRepositoryProvider).documents());
