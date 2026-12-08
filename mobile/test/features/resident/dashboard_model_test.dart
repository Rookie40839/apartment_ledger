import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dashboard_repository.dart';
import 'package:apartment_ledger/features/resident/dashboard_screen.dart';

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

    expect(find.text('₹12,345.00'), findsOneWidget);
    expect(find.text('View and pay'), findsOneWidget);
    expect(find.text('3'), findsOneWidget);
    expect(find.text('5'), findsOneWidget);
  });

  testWidgets('nothing due shows the paid-up message instead of a pay button', (tester) async {
    final repo = _Repo(() async => const ResidentDashboard(
        totalUnpaidAmount: 0, pendingComplaints: 0, upcomingMeetings: 0, unreadNotices: 0));
    await tester.pumpWidget(_app(repo));
    await tester.pumpAndSettle();

    expect(find.text("You're all paid up."), findsOneWidget);
    expect(find.text('View and pay'), findsNothing);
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

    expect(find.text('₹1.00'), findsOneWidget);
    expect(repo.calls, 2);
  });
}
