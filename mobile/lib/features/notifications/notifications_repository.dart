import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

/// One in-app notification (`Notification` entity on the server). Same shape for
/// residents and staff; the server only ever returns the caller's own.
class AppNotification {
  const AppNotification({
    required this.id,
    required this.type,
    required this.title,
    required this.body,
    required this.read,
    required this.createdAt,
    this.link,
  });
  final String id;
  final String type;
  final String title;
  final String body;
  final bool read;
  final DateTime createdAt;
  final String? link;

  factory AppNotification.fromJson(Map<String, dynamic> j) {
    final created = DateTime.tryParse(jsonStr(j, 'createdAt'));
    if (created == null) throw const FormatException('Invalid "createdAt"');
    return AppNotification(
      id: jsonStr(j, 'id'),
      type: jsonStr(j, 'type'),
      title: jsonStr(j, 'title'),
      body: jsonStr(j, 'body'),
      // Lombok's `boolean isRead` serialises as "read".
      read: jsonBool(j, 'read', alt: 'isRead'),
      createdAt: created,
      link: jsonStrOrNull(j, 'link'),
    );
  }
}

/// One page of `GET /operations/notifications` (a hand-built map, not a Spring Page).
class NotificationPage {
  const NotificationPage({required this.items, required this.page, required this.totalPages, required this.unreadCount});
  final List<AppNotification> items;
  final int page; // zero-based
  final int totalPages;
  final int unreadCount;

  bool get hasMore => page + 1 < totalPages;

  factory NotificationPage.fromJson(Map<String, dynamic> j) {
    final content = j['content'];
    if (content is! List) throw const FormatException('Missing or invalid "content"');
    return NotificationPage(
      items: [for (final n in content) AppNotification.fromJson(n as Map<String, dynamic>)],
      page: jsonInt(j, 'page'),
      totalPages: jsonInt(j, 'totalPages'),
      unreadCount: jsonInt(j, 'unreadCount'),
    );
  }
}

/// Appends [next] to [current], dropping anything already shown. New notifications
/// arriving between page loads shift the pages, so a page can repeat items.
List<AppNotification> mergePages(List<AppNotification> current, List<AppNotification> next) {
  final seen = {for (final n in current) n.id};
  return [...current, for (final n in next) if (seen.add(n.id)) n];
}

abstract class NotificationsRepository {
  Future<NotificationPage> page(int page, {int size = 20});
  Future<void> markRead(String id);
  Future<void> markAllRead();
}

class DioNotificationsRepository implements NotificationsRepository {
  DioNotificationsRepository(this._dio);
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
  Future<NotificationPage> page(int page, {int size = 20}) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('/operations/notifications',
            queryParameters: {'page': page, 'size': size});
        return NotificationPage.fromJson(res.data!);
      });

  @override
  Future<void> markRead(String id) => _run(() => _dio.post<void>('/operations/notifications/$id/read'));

  @override
  Future<void> markAllRead() => _run(() => _dio.post<void>('/operations/notifications/mark-all-read'));
}

final notificationsRepositoryProvider =
    Provider<NotificationsRepository>((ref) => DioNotificationsRepository(ref.watch(apiClientProvider).dio));

final notificationsFirstPageProvider =
    FutureProvider.autoDispose<NotificationPage>((ref) => ref.watch(notificationsRepositoryProvider).page(0));

/// The bell badge. A one-item page is the cheapest call that returns the count.
final unreadCountProvider = FutureProvider.autoDispose<int>(
    (ref) async => (await ref.watch(notificationsRepositoryProvider).page(0, size: 1)).unreadCount);
