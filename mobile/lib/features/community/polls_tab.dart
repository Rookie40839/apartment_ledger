import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/motion.dart';

/// Checks what an admin typed into the new-poll form. Values are: question, four options, days open.
({String? error, String? title, List<String> options, int? days}) checkPollInput(List<String> v) {
  final title = v[0].trim();
  if (title.isEmpty) return (error: 'A question is required.', title: null, options: const [], days: null);
  final options = [for (final o in v.sublist(1, v.length - 1)) if (o.trim().isNotEmpty) o.trim()];
  if (options.length < 2) return (error: 'Give at least two options.', title: null, options: const [], days: null);
  final unique = {for (final o in options) o.toLowerCase()};
  if (unique.length != options.length) {
    return (error: 'Options must be different from each other.', title: null, options: const [], days: null);
  }
  final daysText = v.last.trim();
  int? days;
  if (daysText.isNotEmpty) {
    days = int.tryParse(daysText);
    if (days == null || days < 1 || days > 90) {
      return (error: 'Days open must be a number from 1 to 90.', title: null, options: const [], days: null);
    }
  }
  return (error: null, title: title, options: options, days: days);
}

/// "40%" for a share of votes; "0%" when nobody has voted yet.
String percentLabel(int votes, int total) => total <= 0 ? '0%' : '${(votes * 100 / total).round()}%';

class PollsTab extends ConsumerWidget {
  const PollsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = roleOf(ref);
    final manage = role?.canManageCommunity ?? false;
    return Scaffold(
      floatingActionButton: manage
          ? DarkPillFab(
              onPressed: () => _create(context, ref),
              label: 'New poll',
            )
          : null,
      body: AsyncBody<List<Poll>>(
        value: ref.watch(pollsProvider),
        onRetry: () => ref.invalidate(pollsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(pollsProvider);
            await ref.read(pollsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 88),
            children: staggered([
              ...communityHeader(title: 'Polls', subtitle: 'Vote on what the committee asks.', screen: 'COMMUNITY'),
              if (list.isEmpty)
                const Padding(padding: EdgeInsets.only(top: 60), child: Center(child: Text('No polls yet.')))
              else
                for (final p in list)
                  _PollCard(key: ValueKey(p.id), poll: p, canVote: role == AppRole.resident, canClose: manage),
            ]),
          ),
        ),
      ),
    );
  }

  Future<void> _create(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context,
        title: 'New poll',
        labels: const ['Question', 'Option 1', 'Option 2', 'Option 3 (optional)', 'Option 4 (optional)', 'Days open (optional)'],
        maxLines: const [3],
        confirm: 'Create');
    if (v == null || !context.mounted) return;
    final input = checkPollInput(v);
    if (input.error != null) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(input.error!)));
      return;
    }
    final ok = await runWithToast(
      context,
      () => ref.read(communityRepositoryProvider).createPoll(
            title: input.title!,
            expiresAt: input.days == null ? null : DateTime.now().add(Duration(days: input.days!)),
            options: input.options,
          ),
    );
    if (ok) ref.invalidate(pollsProvider);
  }
}

class _PollCard extends ConsumerStatefulWidget {
  const _PollCard({super.key, required this.poll, required this.canVote, required this.canClose});
  final Poll poll;
  final bool canVote;
  final bool canClose;

  @override
  ConsumerState<_PollCard> createState() => _PollCardState();
}

class _PollCardState extends ConsumerState<_PollCard> {
  String? _choice;
  bool _busy = false;

  Future<void> _vote() async {
    final choice = _choice;
    if (choice == null || _busy) return;
    setState(() => _busy = true);
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).vote(widget.poll.id, choice));
    if (!mounted) return;
    setState(() => _busy = false);
    // Reload either way: on "already voted" the refreshed card shows the results.
    ref.invalidate(pollsProvider);
    if (ok) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Vote recorded.')));
  }

  Future<void> _close() async {
    final sure = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Close this poll?'),
        content: const Text('Residents will no longer be able to vote.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Close poll')),
        ],
      ),
    );
    if (sure != true || !mounted) return;
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).closePoll(widget.poll.id));
    if (ok) ref.invalidate(pollsProvider);
  }

  Future<void> _remove() async {
    final sure = await confirmAction(context,
        title: 'Remove this poll?', text: 'Residents will no longer see it or its results.', confirm: 'Remove poll');
    if (!sure || !mounted) return;
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).removePoll(widget.poll.id));
    if (ok) ref.invalidate(pollsProvider);
  }

  @override
  Widget build(BuildContext context) {
    final poll = widget.poll;
    final voting = widget.canVote && poll.open && !poll.hasVoted;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(poll.title, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 4),
          Text(
            [
              poll.open ? 'Open' : 'Closed',
              if (poll.open && poll.expiresAt != null) 'closes ${dayLabel(poll.expiresAt)}',
              if (poll.hasVoted) 'your flat has voted',
            ].join(' · '),
            style: const TextStyle(color: AppColors.neutral500),
          ),
          if (poll.description != null && poll.description!.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(poll.description!),
          ],
          const SizedBox(height: 8),
          if (voting) ...[
            for (final o in poll.options)
              ListTile(
                contentPadding: EdgeInsets.zero,
                dense: true,
                leading: Icon(_choice == o.id ? Icons.radio_button_checked : Icons.radio_button_unchecked),
                title: Text(o.text),
                onTap: _busy ? null : () => setState(() => _choice = o.id),
              ),
            const SizedBox(height: 8),
            FilledButton(
              onPressed: _choice == null || _busy ? null : _vote,
              child: _busy
                  ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                  : const Text('Vote (one vote per flat)'),
            ),
          ] else if (poll.showResults) ...[
            for (final o in poll.options) _ResultRow(option: o, total: poll.totalVotes ?? 0),
            const SizedBox(height: 4),
            Text('${poll.totalVotes} ${poll.totalVotes == 1 ? 'vote' : 'votes'} · votes are anonymous',
                style: const TextStyle(color: AppColors.neutral500)),
          ] else ...[
            for (final o in poll.options) Padding(padding: const EdgeInsets.symmetric(vertical: 2), child: Text('• ${o.text}')),
          ],
          if (widget.canClose) ...[
            const SizedBox(height: 8),
            Row(mainAxisAlignment: MainAxisAlignment.end, children: [
              TextButton(onPressed: _remove, child: const Text('Remove')),
              if (poll.open) TextButton(onPressed: _close, child: const Text('Close poll')),
            ]),
          ],
        ]),
      ),
    );
  }
}

class _ResultRow extends StatelessWidget {
  const _ResultRow({required this.option, required this.total});
  final PollOption option;
  final int total;

  @override
  Widget build(BuildContext context) {
    final votes = option.votes ?? 0;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Expanded(child: Text(option.text)),
          Text('$votes · ${percentLabel(votes, total)}'),
        ]),
        const SizedBox(height: 4),
        AnimatedBar(value: total <= 0 ? 0 : votes / total, height: 6),
      ]),
    );
  }
}
