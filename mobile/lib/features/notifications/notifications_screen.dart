import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../core/router.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'notifications_repository.dart';

/// The signed-in user's notifications, newest first. Shared by the resident and admin shells.
/// Page 0 comes from [notificationsFirstPageProvider]; later pages are appended here.
class NotificationsScreen extends ConsumerStatefulWidget {
  const NotificationsScreen({super.key});
  @override
  ConsumerState<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends ConsumerState<NotificationsScreen> {
  List<AppNotification> _more = const [];
  NotificationPage? _lastPage; // the last extra page loaded, if any
  bool _loadingMore = false;
  String? _moreError;
  final Set<String> _readIds = {};
  bool _allRead = false;

  bool _isRead(AppNotification n) => _allRead || n.read || _readIds.contains(n.id);

  void _snack(String text) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  Future<void> _refresh() async {
    setState(() {
      _more = const [];
      _lastPage = null;
      _moreError = null;
      _readIds.clear();
      _allRead = false;
    });
    ref.invalidate(unreadCountProvider);
    ref.invalidate(notificationsFirstPageProvider);
    await ref.read(notificationsFirstPageProvider.future);
  }

  Future<void> _loadMore(NotificationPage first) async {
    if (_loadingMore) return;
    final next = (_lastPage ?? first).page + 1;
    setState(() {
      _loadingMore = true;
      _moreError = null;
    });
    try {
      final page = await ref.read(notificationsRepositoryProvider).page(next);
      if (!mounted) return;
      setState(() {
        _more = [..._more, ...page.items];
        _lastPage = page;
      });
    } on ApiError catch (e) {
      if (mounted) setState(() => _moreError = e.message);
    } finally {
      if (mounted) setState(() => _loadingMore = false);
    }
  }

  Future<void> _markRead(AppNotification n) async {
    if (_isRead(n)) return;
    setState(() => _readIds.add(n.id));
    try {
      await ref.read(notificationsRepositoryProvider).markRead(n.id);
      if (mounted) ref.invalidate(unreadCountProvider);
    } on ApiError catch (e) {
      if (!mounted) return;
      setState(() => _readIds.remove(n.id));
      _snack(e.message);
    }
  }

  /// Marks it read, and opens what it is about when the app has a screen for it.
  void _open(AppNotification n) {
    unawaited(_markRead(n));
    final route = routeForLink(n.link);
    if (route != null) context.go(route);
  }

  Future<void> _markAllRead() async {
    try {
      await ref.read(notificationsRepositoryProvider).markAllRead();
      if (!mounted) return;
      setState(() => _allRead = true);
      ref.invalidate(unreadCountProvider);
    } on ApiError catch (e) {
      if (mounted) _snack(e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final value = ref.watch(notificationsFirstPageProvider);
    final first = value.valueOrNull;
    final showMarkAll = first != null && !_allRead && mergePages(first.items, _more).any((n) => !_isRead(n));
    return Scaffold(
      appBar: AppBar(
        title: const Text('Notifications'),
        actions: [
          if (showMarkAll)
            IconButton(tooltip: 'Mark all read', icon: const Icon(Icons.done_all), onPressed: _markAllRead),
        ],
      ),
      body: AsyncBody<NotificationPage>(
        value: value,
        onRetry: () => ref.invalidate(notificationsFirstPageProvider),
        data: (first) {
          final items = mergePages(first.items, _more);
          final hasMore = (_lastPage ?? first).hasMore;
          if (items.isEmpty) {
            return RefreshIndicator(
              onRefresh: _refresh,
              child: ListView(physics: const AlwaysScrollableScrollPhysics(), children: const [
                Padding(padding: EdgeInsets.all(32), child: Center(child: Text('No notifications yet.'))),
              ]),
            );
          }
          return RefreshIndicator(
            onRefresh: _refresh,
            // DS4 (SYS-01): one card per notification; unread ones carry the action-blue dot.
            child: ListView.builder(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 16),
              itemCount: items.length + (hasMore ? 1 : 0),
              itemBuilder: (_, i) {
                if (i == items.length) return _moreFooter(first);
                final n = items[i];
                final read = _isRead(n);
                return Card(
                  color: read ? AppColors.surface : AppColors.actionSoft,
                  child: ListTile(
                    leading: Icon(
                      read ? Icons.notifications_none : Icons.notifications_active,
                      color: read ? AppColors.textMuted : AppColors.action,
                    ),
                    title: Text(n.title, style: TextStyle(fontWeight: read ? FontWeight.normal : FontWeight.w600)),
                    subtitle: Text('${n.body}\n${DateFormat('d MMM y, h:mm a').format(n.createdAt.toLocal())}'),
                    isThreeLine: true,
                    trailing: read
                        ? null
                        : const DecoratedBox(
                            decoration: BoxDecoration(color: AppColors.action, shape: BoxShape.circle),
                            child: SizedBox(width: 8, height: 8),
                          ),
                    onTap: () => _open(n),
                  ),
                );
              },
            ),
          );
        },
      ),
    );
  }

  Widget _moreFooter(NotificationPage first) {
    if (_loadingMore) {
      return const Padding(padding: EdgeInsets.all(16), child: Center(child: CircularProgressIndicator()));
    }
    return Padding(
      padding: const EdgeInsets.all(8),
      child: Column(children: [
        if (_moreError != null) Text(_moreError!, textAlign: TextAlign.center),
        TextButton(onPressed: () => _loadMore(first), child: Text(_moreError == null ? 'Load more' : 'Retry')),
      ]),
    );
  }
}
