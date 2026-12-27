import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/features/notifications/notification_bell.dart' show badgeText;
import 'package:apartment_ledger/features/notifications/notifications_repository.dart';
import 'package:apartment_ledger/features/notifications/notifications_screen.dart';

Map<String, dynamic> _n(String id, {bool read = false, String key = 'read'}) => {
      'id': id,
      'societyId': 's1',
      'userId': 'u1',
      'userType': 'RESIDENT',
      'type': 'NOTICE',
      'title': 'Title $id',
      'body': 'Body $id',
      'link': null,
      key: read,
      'createdAt': '2026-12-08T10:00:00+05:30',
      'archivedAt': null,
    };

AppNotification _item(String id, {bool read = false}) => AppNotification.fromJson(_n(id, read: read));

class _Repo extends Fake implements NotificationsRepository {
  final pages = <int, NotificationPage>{};
  final marked = <String>[];
  int markAllCalls = 0;

  @override
  Future<NotificationPage> page(int page, {int size = 20}) async => pages[page]!;

  @override
  Future<void> markRead(String id) async => marked.add(id);

  @override
  Future<void> markAllRead() async => markAllCalls++;
}

void main() {
  group('AppNotification.fromJson', () {
    test('reads the Lombok "read" key', () {
      final n = AppNotification.fromJson(_n('a', read: true));
      expect(n.id, 'a');
      expect(n.title, 'Title a');
      expect(n.body, 'Body a');
      expect(n.type, 'NOTICE');
      expect(n.read, isTrue);
      expect(n.link, isNull);
      expect(n.createdAt.toUtc(), DateTime.utc(2026, 12, 8, 4, 30));
    });

    test('also accepts "isRead"', () {
      expect(AppNotification.fromJson(_n('a', read: true, key: 'isRead')).read, isTrue);
    });

    test('throws on a missing title or time', () {
      expect(() => AppNotification.fromJson({..._n('a')}..remove('title')), throwsFormatException);
      expect(() => AppNotification.fromJson({..._n('a'), 'createdAt': 'nope'}), throwsFormatException);
    });
  });

  group('NotificationPage.fromJson', () {
    test('reads the page map and knows when more pages exist', () {
      final p = NotificationPage.fromJson({
        'content': [_n('a'), _n('b')],
        'page': 0,
        'size': 2,
        'totalElements': 3,
        'totalPages': 2,
        'unreadCount': 3,
      });
      expect(p.items.map((n) => n.id), ['a', 'b']);
      expect(p.unreadCount, 3);
      expect(p.hasMore, isTrue);
    });

    test('the last page has no more', () {
      final p = NotificationPage.fromJson(
          {'content': [], 'page': 1, 'size': 20, 'totalElements': 20, 'totalPages': 2, 'unreadCount': 0});
      expect(p.hasMore, isFalse);
    });

    test('a missing unreadCount throws instead of becoming 0', () {
      expect(() => NotificationPage.fromJson({'content': [], 'page': 0, 'totalPages': 0}), throwsFormatException);
    });
  });

  test('mergePages drops items already shown', () {
    final merged = mergePages([_item('a'), _item('b')], [_item('b'), _item('c')]);
    expect(merged.map((n) => n.id), ['a', 'b', 'c']);
  });

  test('badgeText caps at 99+', () {
    expect(badgeText(5), '5');
    expect(badgeText(99), '99');
    expect(badgeText(100), '99+');
  });

  group('NotificationsScreen', () {
    Future<_Repo> open(WidgetTester tester) async {
      final repo = _Repo()
        ..pages[0] = NotificationPage(items: [_item('a'), _item('b', read: true)], page: 0, totalPages: 2, unreadCount: 2)
        ..pages[1] = NotificationPage(items: [_item('c')], page: 1, totalPages: 2, unreadCount: 2);
      await tester.pumpWidget(ProviderScope(
        overrides: [notificationsRepositoryProvider.overrideWithValue(repo)],
        child: const MaterialApp(home: NotificationsScreen()),
      ));
      await tester.pumpAndSettle();
      return repo;
    }

    testWidgets('tapping an unread notification marks it read once', (tester) async {
      final repo = await open(tester);
      await tester.tap(find.text('Title a'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Title a'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Title b')); // already read
      await tester.pumpAndSettle();
      expect(repo.marked, ['a']);
    });

    testWidgets('Load more appends the next page and then disappears', (tester) async {
      await open(tester);
      expect(find.text('Title c'), findsNothing);
      await tester.tap(find.text('Load more'));
      await tester.pumpAndSettle();
      expect(find.text('Title c'), findsOneWidget);
      expect(find.text('Load more'), findsNothing);
    });

    testWidgets('the unread count covers pages that are not loaded yet', (tester) async {
      await open(tester);
      expect(find.text('2 unread'), findsOneWidget); // one here, one on the next page
      await tester.tap(find.text('Title a'));
      await tester.pumpAndSettle();
      expect(find.text('1 unread'), findsOneWidget);
      expect(find.text('Mark all read'), findsOneWidget);
    });

    testWidgets('Mark all read calls the server and hides the action', (tester) async {
      final repo = await open(tester);
      await tester.tap(find.text('Mark all read'));
      await tester.pumpAndSettle();
      expect(repo.markAllCalls, 1);
      expect(find.text('Mark all read'), findsNothing);
    });
  });
}
