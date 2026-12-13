import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import '../../shared/dark_pill_fab.dart';

class NoticesTab extends ConsumerWidget {
  const NoticesTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = roleOf(ref);
    final manage = role?.canManageCommunity ?? false;
    return Scaffold(
      floatingActionButton: manage
          ? DarkPillFab(
              onPressed: () => _create(context, ref),
              label: 'New notice',
            )
          : null,
      body: AsyncBody<List<Notice>>(
        value: ref.watch(noticesProvider),
        onRetry: () => ref.invalidate(noticesProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(noticesProvider);
            await ref.read(noticesProvider.future);
          },
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 120), Center(child: Text('No notices.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 88),
                  itemCount: list.length,
                  itemBuilder: (_, i) => _NoticeCard(notice: list[i], resident: role == AppRole.resident, manage: manage),
                ),
        ),
      ),
    );
  }

  Future<void> _create(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context,
        title: 'New notice', labels: const ['Title', 'Message'], maxLines: const [1, 5], confirm: 'Post');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty || v[1].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Title and message are required.')));
      return;
    }
    final ok = await runWithToast(
        context, () => ref.read(communityRepositoryProvider).createNotice(title: v[0], body: v[1], urgent: false));
    if (ok) ref.invalidate(noticesProvider);
  }
}

class _NoticeCard extends ConsumerWidget {
  const _NoticeCard({required this.notice, required this.resident, required this.manage});
  final Notice notice;
  final bool resident;
  final bool manage;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final acked = ref.watch(acknowledgedNoticesProvider).contains(notice.id);
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            Expanded(child: Text(notice.title, style: Theme.of(context).textTheme.titleMedium)),
            // DS3 (RES-08): urgent notices carry a red tag.
            if (notice.urgent)
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                decoration: BoxDecoration(color: AppColors.dangerSoft, borderRadius: BorderRadius.circular(AppRadii.pill)),
                child: const Text('URGENT',
                    style: TextStyle(fontFamily: AppFonts.mono, fontSize: 10, color: AppColors.danger, letterSpacing: 1)),
              ),
            if (manage)
              IconButton(
                tooltip: 'Archive',
                icon: const Icon(Icons.archive_outlined),
                onPressed: () => _archive(context, ref),
              ),
          ]),
          const SizedBox(height: 4),
          Text(dayLabel(notice.createdAt), style: const TextStyle(color: AppColors.textMuted, fontSize: 12)),
          const SizedBox(height: 8),
          Text(notice.body),
          if (resident) ...[
            const SizedBox(height: 12),
            OutlinedButton(
              onPressed: acked ? null : () => _ack(context, ref),
              child: Text(acked ? 'Acknowledged' : 'Acknowledge'),
            ),
          ],
        ]),
      ),
    );
  }

  Future<void> _ack(BuildContext context, WidgetRef ref) async {
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).acknowledge(notice.id));
    if (ok) {
      ref.read(acknowledgedNoticesProvider.notifier).update((s) => {...s, notice.id});
    }
  }

  Future<void> _archive(BuildContext context, WidgetRef ref) async {
    final sure = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Archive this notice?'),
        content: const Text('Residents will no longer see it.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Archive')),
        ],
      ),
    );
    if (sure != true || !context.mounted) return;
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).archiveNotice(notice.id));
    if (ok) ref.invalidate(noticesProvider);
  }
}
