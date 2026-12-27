import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';
import '../../shared/segmented_tabs.dart';

class NoticesTab extends ConsumerStatefulWidget {
  const NoticesTab({super.key});

  @override
  ConsumerState<NoticesTab> createState() => _NoticesTabState();
}

class _NoticesTabState extends ConsumerState<NoticesTab> {
  bool _urgentOnly = false;

  @override
  Widget build(BuildContext context) {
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
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 88),
            children: staggered([
              ...communityHeader(
                  title: 'Notice board', subtitle: 'Society-wide notices, newest first.', screen: 'COMMUNITY'),
              SegmentedTabs<bool>(
                segments: const [(false, 'Show all'), (true, 'Urgent only')],
                selected: _urgentOnly,
                onChanged: (v) => setState(() => _urgentOnly = v),
              ),
              const SizedBox(height: 14),
              if (list.isEmpty)
                const Padding(padding: EdgeInsets.only(top: 60), child: Center(child: Text('No notices.')))
              else
                for (final n in list.where((n) => !_urgentOnly || n.urgent))
                  _NoticeCard(notice: n, resident: role == AppRole.resident, manage: manage),
            ]),
          ),
        ),
      ),
    );
  }

  Future<void> _create(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context,
        title: 'New notice', labels: const ['Title', 'Message'], maxLines: const [1, 5], confirm: 'Post', checkbox: 'Urgent');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty || v[1].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Title and message are required.')));
      return;
    }
    final ok = await runWithToast(
        context, () => ref.read(communityRepositoryProvider).createNotice(title: v[0], body: v[1], urgent: v[2] == 'true'));
    if (ok) ref.invalidate(noticesProvider);
  }
}

class _NoticeCard extends ConsumerStatefulWidget {
  const _NoticeCard({required this.notice, required this.resident, required this.manage});
  final Notice notice;
  final bool resident;
  final bool manage;

  @override
  ConsumerState<_NoticeCard> createState() => _NoticeCardState();
}

class _NoticeCardState extends ConsumerState<_NoticeCard> {
  bool _open = false;

  Notice get notice => widget.notice;

  @override
  Widget build(BuildContext context) {
    final acked = ref.watch(acknowledgedNoticesProvider).contains(notice.id);
    final fresh = notice.createdAt != null && DateTime.now().difference(notice.createdAt!).inDays < 3;
    return AppCard(
      margin: const EdgeInsets.only(bottom: 12),
      onTap: () => setState(() => _open = !_open),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          // DS3 (RES-08): urgent notices carry a red tag.
          StatusPill(notice.urgent ? 'Urgent' : 'Notice', tone: notice.urgent ? PillTone.red : PillTone.grey),
          if (fresh) ...[const SizedBox(width: 6), const StatusPill('New', tone: PillTone.ink, dot: false)],
          const Spacer(),
          Text(notice.createdAt == null ? '' : DateFormat('d MMM').format(notice.createdAt!.toLocal()),
              style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
          if (widget.manage)
            IconButton(
              tooltip: 'Archive',
              visualDensity: VisualDensity.compact,
              icon: const Icon(LucideIcons.archive, size: 18),
              onPressed: () => _archive(context, ref),
            ),
        ]),
        const SizedBox(height: 8),
        Text(notice.title, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w700, height: 1.3)),
        const SizedBox(height: 4),
        Row(children: [
          Expanded(
            child: Text(dayLabel(notice.createdAt), style: const TextStyle(color: AppColors.textMuted, fontSize: 12)),
          ),
          AnimatedRotation(
            turns: _open ? 0.5 : 0,
            duration: Motion.fast,
            child: const Icon(LucideIcons.chevronDown, size: 18, color: AppColors.textMuted),
          ),
        ]),
        AnimatedSize(
          duration: Motion.medium,
          curve: Motion.curve,
          alignment: Alignment.topCenter,
          child: _open
              ? Padding(
                  padding: const EdgeInsets.only(top: 10),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    Text(notice.body, style: const TextStyle(fontSize: 13.5, height: 1.45)),
                    if (widget.resident) ...[
                      const SizedBox(height: 12),
                      OutlinedButton(
                        onPressed: acked ? null : () => _ack(context, ref),
                        child: Text(acked ? 'Acknowledged' : 'Acknowledge'),
                      ),
                    ],
                  ]),
                )
              : const SizedBox(width: double.infinity),
        ),
      ]),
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
