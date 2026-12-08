import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import 'discussion_detail_screen.dart';

class DiscussionsTab extends ConsumerWidget {
  const DiscussionsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canPost = roleOf(ref)?.canWrite ?? false;
    return Scaffold(
      floatingActionButton: canPost
          ? FloatingActionButton.extended(
              onPressed: () => _create(context, ref),
              icon: const Icon(Icons.add),
              label: const Text('New topic'),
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
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 120), Center(child: Text('No discussions yet.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 88),
                  itemCount: list.length,
                  itemBuilder: (_, i) {
                    final d = list[i];
                    return Card(
                      child: ListTile(
                        leading: d.pinned ? const Icon(Icons.push_pin, color: AppColors.primary) : null,
                        title: Text(d.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                        subtitle: Text(d.closed ? 'Closed · ${dayLabel(d.createdAt)}' : dayLabel(d.createdAt)),
                        onTap: () => Navigator.of(context)
                            .push(MaterialPageRoute<void>(builder: (_) => DiscussionDetailScreen(discussionId: d.id))),
                      ),
                    );
                  },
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
