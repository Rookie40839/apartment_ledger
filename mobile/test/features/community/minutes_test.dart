import 'dart:typed_data';

import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/community/community_repository.dart';
import 'package:apartment_ledger/features/community/community_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/session_override.dart';

class _Repo extends Fake implements CommunityRepository {
  @override
  Future<List<Notice>> notices() async => const [];
  @override
  Future<List<Meeting>> meetings() async => [
        Meeting(id: 'm1', title: 'AGM 2026', scheduledAt: DateTime.now().subtract(const Duration(days: 3)), hasMinutes: true),
        Meeting(id: 'm2', title: 'Repairs', scheduledAt: DateTime.now().subtract(const Duration(days: 9))),
      ];
  @override
  Future<List<MeetingRsvp>> rsvps(String meetingId) async => [];
  @override
  Future<List<Poll>> polls() async => [];
  @override
  Future<List<Discussion>> discussions() async => const [];
  @override
  Future<void> uploadMinutes(String meetingId, Uint8List pdf) async {}
  @override
  Future<String> minutesUrl(String meetingId) async => 'https://example.invalid/m.pdf';
}

Future<void> _meetings(WidgetTester tester, AppRole role) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), communityRepositoryProvider.overrideWithValue(_Repo())],
    child: const MaterialApp(home: CommunityScreen()),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Meetings').first);
  await tester.pumpAndSettle();
  await tester.tap(find.text('Past')); // both meetings are over
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('everyone can view minutes that exist; residents cannot upload', (tester) async {
    await _meetings(tester, AppRole.resident);
    expect(find.text('View minutes'), findsOneWidget, reason: 'only the meeting that has minutes');
    expect(find.text('Upload minutes'), findsNothing);
    expect(find.text('Replace minutes'), findsNothing);
  });

  testWidgets('admins can upload minutes, or replace them', (tester) async {
    await _meetings(tester, AppRole.admin);
    expect(find.text('View minutes'), findsOneWidget);
    expect(find.text('Replace minutes'), findsOneWidget);
    expect(find.text('Upload minutes'), findsOneWidget);
  });

  for (final role in [AppRole.accountant, AppRole.auditor]) {
    testWidgets('${role.name} can view but not upload', (tester) async {
      await _meetings(tester, role);
      expect(find.text('View minutes'), findsOneWidget);
      expect(find.text('Upload minutes'), findsNothing);
      expect(find.text('Replace minutes'), findsNothing);
    });
  }

  test('only a PDF up to 10 MB is accepted', () {
    expect(minutesFileError('minutes.PDF', 2000), isNull);
    expect(minutesFileError('minutes.docx', 2000), 'Choose a PDF file.');
    expect(minutesFileError('minutes.pdf', 0), isNotNull);
    expect(minutesFileError('minutes.pdf', minutesMaxBytes + 1), isNotNull);
  });

  test('hasMinutes comes from the server and defaults to false', () {
    final at = DateTime.utc(2026, 12, 1).toIso8601String();
    expect(Meeting.fromJson({'id': 'm', 'title': 't', 'scheduledAt': at, 'hasMinutes': true}).hasMinutes, isTrue);
    expect(Meeting.fromJson({'id': 'm', 'title': 't', 'scheduledAt': at}).hasMinutes, isFalse);
  });
}
