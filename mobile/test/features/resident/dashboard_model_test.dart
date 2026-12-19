import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dashboard_repository.dart';
import 'package:apartment_ledger/features/resident/dashboard_screen.dart';
import 'package:apartment_ledger/shared/amount_text.dart';

class _Repo implements DashboardRepository {
  _Repo(this.next);
  Future<ResidentDashboard> Function() next;
  int calls = 0;
  @override
  Future<ResidentDashboard> resident() {
    calls++;
    return next();
  }
}

Widget _app(_Repo repo) => ProviderScope(
      overrides: [dashboardRepositoryProvider.overrideWithValue(repo)],
      child: const MaterialApp(home: ResidentDashboardScreen()),
    );

/// Amounts are drawn by AmountText (₹ apart from the digits), so find them by value.
Finder _amount(int paise) => find.byWidgetPredicate((w) => w is AmountText && w.paise == paise);

void main() {
  group('ResidentDashboard.fromJson', () {
    test('reads the four fields', () {
      final d = ResidentDashboard.fromJson({
        'totalUnpaidAmount': 250050,
        'pendingComplaints': 2,
        'upcomingMeetings': 1,
        'unreadNotices': 4,
      });
      expect(d.totalUnpaidAmount, 250050);
      expect(d.pendingComplaints, 2);
      expect(d.upcomingMeetings, 1);
      expect(d.unreadNotices, 4);
    });

    test('a missing field is an error, not zero', () {
      expect(
        () => ResidentDashboard.fromJson({'pendingComplaints': 0, 'upcomingMeetings': 0, 'unreadNotices': 0}),
        throwsFormatException,
      );
    });
  });

  testWidgets('shows the amount due in rupees and the counts', (tester) async {
    final repo = _Repo(() async => const ResidentDashboard(
        totalUnpaidAmount: 1234500, pendingComplaints: 3, upcomingMeetings: 1, unreadNotices: 5));
    await tester.pumpWidget(_app(repo));
    await tester.pumpAndSettle();

    expect(_amount(1234500), findsOneWidget);
    expect(find.text('View and pay →'), findsOneWidget);
    expect(find.text('3'), findsOneWidget);
    expect(find.text('Latest notices'), findsOneWidget);
  });

  testWidgets('nothing due shows the paid-up message instead of a pay button', (tester) async {
    final repo = _Repo(() async => const ResidentDashboard(
        totalUnpaidAmount: 0, pendingComplaints: 0, upcomingMeetings: 0, unreadNotices: 0));
    await tester.pumpWidget(_app(repo));
    await tester.pumpAndSettle();

    expect(find.text("You're all paid up."), findsOneWidget);
    expect(find.text('View and pay →'), findsNothing);
    expect(find.text('Pay now →'), findsNothing);
  });

  testWidgets('an error shows its message and Retry loads again', (tester) async {
    var fail = true;
    final repo = _Repo(() async {
      if (fail) throw const ApiError("Can't reach the server.");
      return const ResidentDashboard(
          totalUnpaidAmount: 100, pendingComplaints: 0, upcomingMeetings: 0, unreadNotices: 0);
    });
    await tester.pumpWidget(_app(repo));
    await tester.pumpAndSettle();
    expect(find.text("Can't reach the server."), findsOneWidget);

    fail = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(_amount(100), findsOneWidget);
    expect(repo.calls, 2);
  });

  group('DS3 fields', () {
    final full = {
      'totalUnpaidAmount': 850000,
      'pendingComplaints': 1,
      'upcomingMeetings': 2,
      'unreadNotices': 4,
      'aptCode': 'GRE000042',
      'flatLabel': 'B-402',
      'overdueAmountPaise': 520000,
      'overdueBillCount': 2,
      'oldestOverdueBill': {
        'billId': 'b-1',
        'billingMonth': '2026-11-01',
        'dueDate': '2026-11-10',
        'outstandingPaise': 160000,
        'daysOverdue': 33,
        'billType': 'MAINTENANCE',
      },
      'nextMeeting': {
        'id': 'm-1',
        'title': 'Water tank cleaning',
        'scheduledAt': '2026-12-15T18:30:00+05:30',
        'venue': 'Clubhouse',
        'myRsvp': 'MAYBE',
      },
      'latestNotices': [
        {'id': 'n-1', 'title': 'Lift maintenance', 'urgent': true, 'createdAt': '2026-12-12T09:00:00+05:30'},
        {'id': 'n-2', 'title': 'Diwali party', 'urgent': false, 'createdAt': '2026-12-10T09:00:00+05:30'},
      ],
    };

    test('reads every new field', () {
      final d = ResidentDashboard.fromJson(full);
      expect(d.aptCode, 'GRE000042');
      expect(d.flatLabel, 'B-402');
      expect(d.overdueAmountPaise, 520000);
      expect(d.overdueBillCount, 2);
      expect(d.oldestOverdueBill!.billId, 'b-1');
      expect(d.oldestOverdueBill!.dueDate, DateTime(2026, 11, 10));
      expect(d.oldestOverdueBill!.outstandingPaise, 160000);
      expect(d.oldestOverdueBill!.daysOverdue, 33);
      expect(d.nextMeeting!.title, 'Water tank cleaning');
      expect(d.nextMeeting!.myRsvp, 'MAYBE');
      expect(d.nextMeeting!.rsvpLabel, 'You said maybe');
      expect(d.latestNotices.map((n) => n.title), ['Lift maintenance', 'Diwali party']);
      expect(d.latestNotices.first.urgent, isTrue);
    });

    test('an older server without them still works, with empty values', () {
      final d = ResidentDashboard.fromJson(
          {'totalUnpaidAmount': 0, 'pendingComplaints': 0, 'upcomingMeetings': 0, 'unreadNotices': 0});
      expect(d.aptCode, isNull);
      expect(d.overdueAmountPaise, 0);
      expect(d.oldestOverdueBill, isNull);
      expect(d.nextMeeting, isNull);
      expect(d.latestNotices, isEmpty);
    });

    test('a broken nested value is an error, not a silent blank', () {
      final broken = Map<String, dynamic>.from(full)
        ..['oldestOverdueBill'] = {'billId': 'b-1', 'billingMonth': 'soon', 'dueDate': '2026-11-10',
            'outstandingPaise': 1, 'daysOverdue': 1};
      expect(() => ResidentDashboard.fromJson(broken), throwsFormatException);
    });

    test('RSVP labels', () {
      NextMeeting m(String? r) => NextMeeting(id: 'm', title: 't', scheduledAt: DateTime(2026), myRsvp: r);
      expect(m('ATTENDING').rsvpLabel, 'You are attending');
      expect(m('NOT_ATTENDING').rsvpLabel, 'You are not attending');
      expect(m(null).rsvpLabel, 'You have not replied');
    });

    test('welcome line uses the first name only', () {
      expect(welcomeLine('Priya Rao'), 'Welcome back, Priya!');
      expect(welcomeLine('  '), 'Welcome back!');
      expect(welcomeLine(null), 'Welcome back!');
    });

    testWidgets('home shows the overdue card, apartment code, next meeting and notices', (tester) async {
      tester.view.physicalSize = const Size(800, 2400);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final d = ResidentDashboard.fromJson(full);
      await tester.pumpWidget(_app(_Repo(() async => d)));
      await tester.pumpAndSettle();

      expect(find.text('OVERDUE · PAY TODAY'), findsOneWidget);
      expect(_amount(520000), findsOneWidget);
      expect(find.textContaining('November bill was due on 10 Nov'), findsOneWidget);
      expect(find.textContaining('2 bills are overdue'), findsOneWidget);
      expect(find.text('Pay now'), findsOneWidget);
      expect(find.text('GRE000042'), findsOneWidget);
      expect(find.text('Flat B-402'), findsNWidgets(2)); // under the greeting and on the code card
      expect(find.text('Water tank cleaning'), findsOneWidget);
      expect(find.text('Maybe'), findsOneWidget); // the RSVP choices, with the saved answer picked
      expect(find.text('Lift maintenance'), findsOneWidget);
      expect(find.textContaining('Urgent'), findsOneWidget);
      expect(find.text('Diwali party'), findsOneWidget);
      for (final label in ['Pay dues', 'Raise complaint', 'Documents', 'Community']) {
        expect(find.text(label), findsOneWidget, reason: label);
      }
    });
  });
}
