import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/community/community_repository.dart';
import 'package:apartment_ledger/features/community/community_screen.dart';

import '../../helpers/session_override.dart';

class _Repo extends Fake implements CommunityRepository {
  @override
  Future<List<Notice>> notices() async =>
      [const Notice(id: 'n1', title: 'Water cut', body: 'Tomorrow 10 to 12', urgent: false)];

  @override
  Future<List<Meeting>> meetings() async =>
      [Meeting(id: 'm1', title: 'AGM', scheduledAt: DateTime.now().add(const Duration(days: 3)))];

  @override
  Future<List<MeetingRsvp>> rsvps(String meetingId) async => [];

  @override
  Future<List<Poll>> polls() async => [];

  @override
  Future<List<Discussion>> discussions() async =>
      [const Discussion(id: 'd1', title: 'Parking', body: 'Visitor slots', pinned: false, closed: false)];
}

Future<void> _open(WidgetTester tester, AppRole role) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), communityRepositoryProvider.overrideWithValue(_Repo())],
    child: const MaterialApp(home: CommunityScreen()),
  ));
  await tester.pumpAndSettle();
}

Future<void> _tab(WidgetTester tester, String name) async {
  await tester.tap(find.text(name).first); // the section chips under the header
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('resident can acknowledge and RSVP, but cannot post notices or schedule meetings', (tester) async {
    await _open(tester, AppRole.resident);
    expect(find.text('Water cut'), findsOneWidget);
    await tester.tap(find.text('Water cut')); // a notice opens to its text and Acknowledge
    await tester.pumpAndSettle();
    expect(find.text('Acknowledge'), findsOneWidget);
    expect(find.text('New notice'), findsNothing);

    await _tab(tester, 'Meetings');
    expect(find.text('Attending'), findsOneWidget);
    expect(find.text('Schedule meeting'), findsNothing);

    await _tab(tester, 'Discussions');
    expect(find.text('New thread'), findsOneWidget);
  });

  testWidgets('admin can post notices and schedule meetings, but has no acknowledge or RSVP', (tester) async {
    await _open(tester, AppRole.admin);
    expect(find.text('New notice'), findsOneWidget);
    await tester.tap(find.text('Water cut'));
    await tester.pumpAndSettle();
    expect(find.text('Acknowledge'), findsNothing);

    await _tab(tester, 'Meetings');
    expect(find.text('Schedule meeting'), findsOneWidget);
    expect(find.text('Attending'), findsNothing);
  });

  testWidgets('auditor and accountant can read but not write anything', (tester) async {
    await _open(tester, AppRole.auditor);
    expect(find.text('Water cut'), findsOneWidget);
    expect(find.text('New notice'), findsNothing);
    await tester.tap(find.text('Water cut'));
    await tester.pumpAndSettle();
    expect(find.text('Acknowledge'), findsNothing);
    await _tab(tester, 'Discussions');
    expect(find.text('New thread'), findsNothing);
  });

  testWidgets('accountant cannot post notices (the server would refuse)', (tester) async {
    await _open(tester, AppRole.accountant);
    expect(find.text('New notice'), findsNothing);
    await _tab(tester, 'Meetings');
    expect(find.text('Schedule meeting'), findsNothing);
  });
}
