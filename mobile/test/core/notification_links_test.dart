import 'dart:async';

import 'package:apartment_ledger/core/push.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/core/router.dart';
import 'package:apartment_ledger/core/version_check.dart';
import 'package:apartment_ledger/features/notifications/notifications_repository.dart';
import 'package:apartment_ledger/features/notifications/notifications_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../helpers/session_override.dart';

/// Every link the server writes (grep the backend for sendNotification and notifyActiveResidents).
const _resident = {
  '/resident/bills/b1': '/resident/dues/bill/b1',
  '/resident/dues/bill/b1': '/resident/dues/bill/b1',
  '/resident/dues': '/resident/dues',
  '/resident/payments/p1/receipt': '/resident/dues',
  '/resident/helpdesk/c1': '/resident/helpdesk/c/c1',
  '/resident/community': '/resident/community',
  '/community/notices/n1': '/resident/community',
  '/community/meetings/m1': '/resident/community?tab=meetings',
  '/community/polls/p1': '/resident/community?tab=polls',
};
const _admin = {
  '/admin': '/admin',
  '/admin/ledger': '/admin/ledger',
  '/admin/accounting/advances': '/admin/ledger',
  '/admin/accounting/payments/submitted': '/admin/billing?tab=payments',
  '/admin/helpdesk/c1': '/admin/helpdesk/c/c1',
  '/admin/community/discussions': '/admin/more/community?tab=discussions',
};

class _Repo extends Fake implements NotificationsRepository {
  _Repo(this.links);
  final List<String?> links;
  final marked = <String>[];

  @override
  Future<NotificationPage> page(int page, {int size = 20}) async => NotificationPage(
        items: [
          for (final (i, link) in links.indexed)
            AppNotification(
                id: 'n$i', type: 'X', title: 'Title $i', body: 'Body', read: false, createdAt: DateTime(2026, 12, 8), link: link),
        ],
        page: 0,
        totalPages: 1,
        unreadCount: links.length,
      );

  @override
  Future<void> markRead(String id) async => marked.add(id);
}

void main() {
  test('every link the server sends has a screen that exists', () {
    final container = ProviderContainer(overrides: [
      sessionOverride(AppRole.resident),
      versionCheckProvider.overrideWith((ref) async => VersionCheck.ok),
    ]);
    addTearDown(container.dispose);
    final router = container.read(routerProvider);
    for (final e in {..._resident, ..._admin}.entries) {
      expect(routeForLink(e.key), e.value, reason: e.key);
      final match = router.configuration.findMatch(Uri.parse(e.value));
      expect(match.isError || match.isEmpty, isFalse, reason: e.value);
    }
  });

  test('a link the app does not know, or one to another site, opens nothing', () {
    for (final link in [null, '', '/somewhere/else', '/resident/bills', 'https://evil.example/resident/dues', '//evil.example/admin']) {
      expect(routeForLink(link), isNull, reason: '$link');
    }
  });

  testWidgets('tapping a notification marks it read and opens its screen; an unknown link only marks it', (tester) async {
    final repo = _Repo(['/nowhere', '/resident/bills/b1']);
    final router = GoRouter(initialLocation: '/alerts', routes: [
      GoRoute(path: '/alerts', builder: (_, __) => const NotificationsScreen()),
      GoRoute(path: '/resident/dues/bill/:id', builder: (_, s) => Text('Bill ${s.pathParameters['id']}')),
    ]);
    addTearDown(router.dispose);
    await tester.pumpWidget(ProviderScope(
      overrides: [notificationsRepositoryProvider.overrideWithValue(repo)],
      child: MaterialApp.router(routerConfig: router),
    ));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Title 0'));
    await tester.pumpAndSettle();
    expect(find.text('Title 0'), findsOneWidget);
    expect(repo.marked, ['n0']);

    await tester.tap(find.text('Title 1'));
    await tester.pumpAndSettle();
    expect(find.text('Bill b1'), findsOneWidget);
    expect(repo.marked, ['n0', 'n1']);
  });

  group('a tapped push', () {
    Future<(ProviderContainer, GoRouter, Completer<VersionCheck>)> start(WidgetTester tester) async {
      final version = Completer<VersionCheck>();
      final container = ProviderContainer(overrides: [
        sessionOverride(AppRole.resident),
        versionCheckProvider.overrideWith((ref) => version.future),
      ]);
      addTearDown(container.dispose);
      final router = container.read(routerProvider);
      await tester.pump();
      return (container, router, version);
    }

    String? wanted(GoRouter r) => r.routeInformationProvider.value.uri.toString();

    testWidgets('that started the app waits for the splash, then opens once', (tester) async {
      final (container, router, version) = await start(tester);
      container.read(pushLinkProvider.notifier).state = '/resident/dues/bill/b1';
      await tester.pump();
      expect(wanted(router), '/');
      expect(container.read(pushLinkProvider), '/resident/dues/bill/b1');

      version.complete(VersionCheck.ok);
      await tester.pump();
      await tester.pump();
      expect(wanted(router), '/resident/dues/bill/b1');
      expect(container.read(pushLinkProvider), isNull);
    });

    testWidgets('does not get past a required update', (tester) async {
      final (container, router, version) = await start(tester);
      container.read(pushLinkProvider.notifier).state = '/resident/dues';
      version.complete(const VersionCheck(VersionStatus.updateRequired, updateUrl: 'https://x.y'));
      await tester.pump();
      await tester.pump();
      expect(wanted(router), '/');
      expect(container.read(pushLinkProvider), isNull);
    });
  });
}
