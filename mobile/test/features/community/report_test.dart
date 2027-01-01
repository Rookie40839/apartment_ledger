import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/community/community_repository.dart';
import 'package:apartment_ledger/features/community/discussion_detail_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/session_override.dart';

class _Repo extends Fake implements CommunityRepository {
  final reports = <(String, String?, String)>[];
  final removed = <(String, String)>[];
  @override
  Future<List<Discussion>> discussions() async =>
      const [Discussion(id: 'd1', title: 'Lift', body: 'Slow', pinned: false, closed: false)];
  @override
  Future<List<DiscussionReply>> replies(String id) async => const [DiscussionReply(id: 'r1', body: 'Rude words')];
  @override
  Future<void> report(String id, {String? replyId, required String reason}) async => reports.add((id, replyId, reason));
  @override
  Future<void> removeReply(String id, String replyId) async => removed.add((id, replyId));
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), communityRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: DiscussionDetailScreen(discussionId: 'd1')),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('a resident reports the discussion with a reason', (tester) async {
    final repo = await _open(tester, AppRole.resident);
    await tester.tap(find.byTooltip('Report'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Spam or a scam'));
    await tester.pumpAndSettle();
    expect(repo.reports, [('d1', null, 'Spam or a scam')]);
    expect(find.textContaining('Reported.'), findsOneWidget);
  });

  testWidgets('a resident reports a reply but cannot remove it; cancelling sends nothing', (tester) async {
    final repo = await _open(tester, AppRole.resident);
    await tester.tap(find.byTooltip('Reply options'));
    await tester.pumpAndSettle();
    expect(find.text('Remove'), findsNothing);
    await tester.tap(find.text('Report'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(repo.reports, isEmpty);
    await tester.tap(find.byTooltip('Reply options'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Report'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Abusive or hateful'));
    await tester.pumpAndSettle();
    expect(repo.reports, [('d1', 'r1', 'Abusive or hateful')]);
  });

  testWidgets('an admin removes a reply after confirming', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    await tester.tap(find.byTooltip('Reply options'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Remove'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Remove'));
    await tester.pumpAndSettle();
    expect(repo.removed, [('d1', 'r1')]);
  });
}
