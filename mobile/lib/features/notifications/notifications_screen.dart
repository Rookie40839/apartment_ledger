import 'dart:async';
import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../core/router.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'notifications_repository.dart';
import '../../shared/ad_strip.dart';
import '../../shared/filter_chips.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';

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

  String? _kind; // null: all

  @override
  Widget build(BuildContext context) {
    final value = ref.watch(notificationsFirstPageProvider);
    final first = value.valueOrNull;
    // The server's count covers every page; what was read here since then comes off it.
    final readHere = first == null
        ? 0
        : mergePages(first.items, _more).where((n) => !n.read && _readIds.contains(n.id)).length;
    final unread = first == null || _allRead ? 0 : math.max(0, first.unreadCount - readHere);
    return Scaffold(
      body: AsyncBody<NotificationPage>(
        value: value,
        onRetry: () => ref.invalidate(notificationsFirstPageProvider),
        data: (first) {
          final items = mergePages(first.items, _more);
          final hasMore = (_lastPage ?? first).hasMore;
          final shown = [for (final n in items) if (_kind == null || notificationKind(n.type) == _kind) n];
          return RefreshIndicator(
            onRefresh: _refresh,
            // DS4 (SYS-01): one card per notification; unread ones carry the green dot.
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
              children: staggered([
                const PageHeader(
                  eyebrow: 'Notifications',
                  title: 'Notifications',
                  subtitle: 'Bills, payments, complaints and community. Newest first.',
                ),
                const AdStrip(placement: AdPlacement.top, screen: 'NOTIFICATIONS'),
                const SizedBox(height: 10),
                FilterChips<String?>(
                  options: const [(null, 'All'), ('BILLS', 'Bills'), ('PAYMENTS', 'Payments'), ('COMPLAINTS', 'Complaints'), ('COMMUNITY', 'Community')],
                  selected: _kind,
                  onSelected: (k) => setState(() => _kind = k),
                ),
                const SizedBox(height: 16),
                Row(children: [
                  Expanded(
                    child: Text(unread == 0 ? 'All read' : '$unread unread',
                        style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                  ),
                  if (unread > 0)
                    TextButton(onPressed: _markAllRead, child: const Text('Mark all read')),
                ]),
                const SizedBox(height: 6),
                if (shown.isEmpty)
                  const Padding(padding: EdgeInsets.all(32), child: Center(child: Text('No notifications yet.')))
                else
                  for (final n in shown) _NotificationCard(n: n, read: _isRead(n), onOpen: () => _open(n)),
                if (hasMore) _moreFooter(first),
              ]),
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

/// Which chip a notification type falls under: BILLS, PAYMENTS, COMPLAINTS or COMMUNITY.
String notificationKind(String? type) {
  final t = (type ?? '').toUpperCase();
  if (t.contains('BILL') || t.contains('LATE_FEE') || t.contains('DUE')) return 'BILLS';
  if (t.contains('PAYMENT') || t.contains('UTR') || t.contains('RECEIPT')) return 'PAYMENTS';
  if (t.contains('COMPLAINT') || t.contains('TICKET') || t.contains('HELPDESK')) return 'COMPLAINTS';
  return 'COMMUNITY';
}

/// SYS-01: an icon tile in the kind's colour, the title with an unread dot, the text, and a
/// footer with the kind, the time and "Open".
class _NotificationCard extends StatelessWidget {
  const _NotificationCard({required this.n, required this.read, required this.onOpen});
  final AppNotification n;
  final bool read;
  final VoidCallback onOpen;

  @override
  Widget build(BuildContext context) {
    final kind = notificationKind(n.type);
    final (icon, bg, fg, label) = switch (kind) {
      'BILLS' => (LucideIcons.receiptText, const Color(0xFFFFF1D9), const Color(0xFFB0700E), 'Bills'),
      'PAYMENTS' => (LucideIcons.creditCard, AppColors.actionSoft, AppColors.forest, 'Payments'),
      'COMPLAINTS' => (LucideIcons.pencil, AppColors.dangerSoft, AppColors.danger, 'Complaints'),
      _ => (LucideIcons.megaphone, const Color(0xFFE6EEFA), const Color(0xFF2F5D9A), 'Community'),
    };
    return AppCard(
      margin: const EdgeInsets.only(bottom: 12),
      onTap: onOpen,
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Container(
          width: 38,
          height: 38,
          decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(10)),
          child: Icon(icon, size: 18, color: fg),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              Flexible(
                child: Text(n.title,
                    style: TextStyle(fontSize: 14.5, fontWeight: read ? FontWeight.w600 : FontWeight.w700, height: 1.3)),
              ),
              if (!read) ...[
                const SizedBox(width: 6),
                const DecoratedBox(
                  decoration: BoxDecoration(color: AppColors.action, shape: BoxShape.circle),
                  child: SizedBox(width: 8, height: 8),
                ),
              ],
            ]),
            const SizedBox(height: 4),
            Text(n.body, style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted, height: 1.4)),
            const SizedBox(height: 10),
            Row(children: [
              TagChip(label),
              const SizedBox(width: 8),
              Expanded(
                child: Text(DateFormat('d MMM, HH:mm').format(n.createdAt.toLocal()),
                    style: const TextStyle(fontSize: 11.5, color: AppColors.textMuted)),
              ),
              const Text('Open', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600, color: AppColors.action)),
              const Icon(LucideIcons.chevronRight, size: 15, color: AppColors.action),
            ]),
          ]),
        ),
      ]),
    );
  }
}
