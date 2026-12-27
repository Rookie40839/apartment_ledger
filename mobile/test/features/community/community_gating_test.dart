import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/community/community_repository.dart';
import 'package:apartment_ledger/features/community/community_screen.dart';

import '../../helpers/session_override.dart';

/// Three days from now, to the minute: the pickers have no seconds.
final _meetingAt = () {
  final d = DateTime.now().add(const Duration(days: 3));
  return DateTime(d.year, d.month, d.day, d.hour, d.minute);
}();

class _Repo extends Fake implements CommunityRepository {
  final calls = <String>[];

  @override
  Future<List<Notice>> notices() async =>
      [const Notice(id: 'n1', title: 'Water cut', body: 'Tomorrow 10 to 12', urgent: false)];

  @override
  Future<List<Meeting>> meetings() async =>
      [Meeting(id: 'm1', title: 'AGM', scheduledAt: _meetingAt)];

  @override
  Future<List<MeetingRsvp>> rsvps(String meetingId) async => [];

  @override
  Future<List<Poll>> polls() async => [
        const Poll(id: 'p1', title: 'Gym hours', open: false, hasVoted: false, options: [PollOption(id: 'o1', text: 'Early')]),
      ];

  @override
  Future<void> removePoll(String pollId) async => calls.add('remove poll $pollId');

  @override
  Future<void> removeDiscussion(String discussionId) async => calls.add('remove discussion $discussionId');

  @override
  Future<void> cancelMeeting(String meetingId) async => calls.add('cancel $meetingId');

  @override
  Future<void> createNotice({required String title, required String body, required bool urgent}) async =>
      calls.add('notice $title urgent=$urgent');

  @override
  Future<void> updateMeeting(String meetingId, {required String title, required DateTime at, String? venue, String? agenda}) async =>
      calls.add('update $meetingId $title ${at.isAtSameMomentAs(_meetingAt)}');

  @override
  Future<List<DiscussionReply>> replies(String discussionId) async => [];

  @override
  Future<List<Discussion>> discussions() async =>
      [const Discussion(id: 'd1', title: 'Parking', body: 'Visitor slots', pinned: false, closed: false)];
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), communityRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: CommunityScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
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
    expect(find.text('Change'), findsNothing);
    expect(find.text('Cancel meeting'), findsNothing);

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

  testWidgets('admin changes and cancels a meeting, after confirming', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    await _tab(tester, 'Meetings');
    await tester.tap(find.text('Change'));
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, 'AGM'), 'Annual meeting');
    await tester.tap(find.text('Next'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('OK')); // the date and the time it already has
    await tester.pumpAndSettle();
    await tester.tap(find.text('OK'));
    await tester.pumpAndSettle();
    expect(repo.calls, ['update m1 Annual meeting true']);

    await tester.tap(find.text('Cancel meeting'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Keep it'));
    await tester.pumpAndSettle();
    expect(repo.calls, hasLength(1));
    await tester.tap(find.text('Cancel meeting'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Cancel meeting'));
    await tester.pumpAndSettle();
    expect(repo.calls.last, 'cancel m1');
  });

  testWidgets('admin removes a poll and a discussion', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    await _tab(tester, 'Polls');
    await tester.tap(find.text('Remove'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Remove poll'));
    await tester.pumpAndSettle();
    await _tab(tester, 'Discussions');
    await tester.tap(find.text('Parking'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Remove'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Remove'));
    await tester.pumpAndSettle();
    expect(repo.calls, ['remove poll p1', 'remove discussion d1']);
    expect(find.text('Discussion'), findsNothing); // back on the list
  });

  testWidgets('a notice is urgent only when the box is ticked', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    for (final urgent in [false, true]) {
      await tester.tap(find.text('New notice'));
      await tester.pumpAndSettle();
      await tester.enterText(find.widgetWithText(TextField, 'Title'), 'T');
      await tester.enterText(find.widgetWithText(TextField, 'Message'), 'M');
      if (urgent) await tester.tap(find.byType(CheckboxListTile));
      await tester.pump();
      await tester.tap(find.text('Post'));
      await tester.pumpAndSettle();
    }
    expect(repo.calls, ['notice T urgent=false', 'notice T urgent=true']);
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
