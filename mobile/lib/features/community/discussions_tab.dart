import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import 'discussion_detail_screen.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';

class DiscussionsTab extends ConsumerWidget {
  const DiscussionsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canPost = roleOf(ref)?.canWrite ?? false;
    return Scaffold(
      floatingActionButton: canPost
          ? DarkPillFab(
              onPressed: () => _create(context, ref),
              label: 'New thread',
            )
          : null,
      body: AsyncBody<List<Discussion>>(
        value: ref.watch(discussionsProvider),
        onRetry: () => ref.invalidate(discussionsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(discussionsProvider);
            await ref.read(discussionsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 88),
            children: staggered([
              ...communityHeader(
                  title: 'Discussions',
                  subtitle: 'Threads from your neighbours and the committee.',
                  screen: 'COMMUNITY'),
              if (list.isEmpty)
                const Padding(padding: EdgeInsets.only(top: 60), child: Center(child: Text('No discussions yet.')))
              else
                for (final d in list) _DiscussionCard(d: d),
            ]),
          ),
        ),
      ),
    );
  }

  Future<void> _create(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context,
        title: 'New topic', labels: const ['Title', 'Message'], maxLines: const [1, 5], confirm: 'Post');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty || v[1].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Title and message are required.')));
      return;
    }
    final ok = await runWithToast(
        context, () => ref.read(communityRepositoryProvider).createDiscussion(title: v[0], body: v[1]));
    if (ok) ref.invalidate(discussionsProvider);
  }
}

/// RES-10: author tile and line, the title, the start of the message, and a footer with
/// "Pinned" or "Closed".
class _DiscussionCard extends StatelessWidget {
  const _DiscussionCard({required this.d});
  final Discussion d;

  @override
  Widget build(BuildContext context) {
    final committee = d.authorType != null && d.authorType != 'RESIDENT';
    final who = committee ? 'Committee' : 'Resident';
    return AppCard(
      margin: const EdgeInsets.only(bottom: 12),
      onTap: () => Navigator.of(context)
          .push(MaterialPageRoute<void>(builder: (_) => DiscussionDetailScreen(discussionId: d.id))),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Container(
          width: 36,
          height: 36,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: committee ? AppColors.actionSoft : const Color(0xFFEEF2EF),
            borderRadius: BorderRadius.circular(10),
          ),
          child: Icon(committee ? LucideIcons.shield : LucideIcons.userRound,
              size: 17, color: committee ? AppColors.forest : AppColors.textMuted),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('$who · ${dayLabel(d.createdAt)}', style: const TextStyle(fontSize: 11.5, color: AppColors.textMuted)),
            const SizedBox(height: 3),
            Text(d.title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, height: 1.3)),
            if (d.body.isNotEmpty) ...[
              const SizedBox(height: 4),
              Text(d.body,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
            ],
            if (d.pinned || d.closed) ...[
              const SizedBox(height: 10),
              Row(children: [
                if (d.pinned)
                  const TagChip('Pinned'),
                if (d.pinned && d.closed) const SizedBox(width: 6),
                if (d.closed) const TagChip('Closed'),
              ]),
            ],
          ]),
        ),
      ]),
    );
  }
}
