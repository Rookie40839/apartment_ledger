import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import '../../shared/chrome.dart';

/// Why someone reports a post or the person who wrote it. Sent to the society's admins as is.
const reportReasons = [
  'Abusive or hateful',
  'Harassment by this person',
  'Sexual or violent content',
  'Spam or a scam',
  "Shares someone's private details",
  'Something else',
];

class DiscussionDetailScreen extends ConsumerStatefulWidget {
  const DiscussionDetailScreen({super.key, required this.discussionId});
  final String discussionId;
  @override
  ConsumerState<DiscussionDetailScreen> createState() => _DiscussionDetailState();
}

class _DiscussionDetailState extends ConsumerState<DiscussionDetailScreen> {
  final _reply = TextEditingController();
  bool _busy = false;

  @override
  void dispose() {
    _reply.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final text = _reply.text.trim();
    if (text.isEmpty || _busy) return;
    setState(() => _busy = true);
    final ok = await runWithToast(
        context, () => ref.read(communityRepositoryProvider).reply(widget.discussionId, text));
    if (ok) {
      _reply.clear();
      ref.invalidate(repliesProvider(widget.discussionId));
    }
    if (mounted) setState(() => _busy = false);
  }

  Future<void> _toggle(Future<void> Function() action) async {
    final ok = await runWithToast(context, action);
    if (ok) ref.invalidate(discussionsProvider);
  }

  Future<void> _remove(Discussion d) async {
    final sure = await confirmAction(context,
        title: 'Remove this discussion?', text: 'Nobody will see it or its replies any more.', confirm: 'Remove');
    if (!sure || !mounted) return;
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).removeDiscussion(d.id));
    if (!ok || !mounted) return;
    Navigator.of(context).pop();
    ref.invalidate(discussionsProvider);
  }

  Future<void> _report({String? replyId}) async {
    final reason = await showDialog<String>(
      context: context,
      builder: (ctx) => SimpleDialog(
        title: Text(replyId == null ? 'Report this discussion' : 'Report this reply'),
        children: [
          const Padding(
            padding: EdgeInsets.fromLTRB(24, 0, 24, 8),
            child: Text("Your society's admins will see the post, who wrote it and your reason. "
                'The person who wrote it is not told.'),
          ),
          for (final r in reportReasons)
            SimpleDialogOption(onPressed: () => Navigator.pop(ctx, r), child: Text(r)),
          SimpleDialogOption(onPressed: () => Navigator.pop(ctx), child: const Text('Cancel')),
        ],
      ),
    );
    if (reason == null || !mounted) return;
    final ok = await runWithToast(context,
        () => ref.read(communityRepositoryProvider).report(widget.discussionId, replyId: replyId, reason: reason));
    if (!ok || !mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(const SnackBar(content: Text("Reported. Your society's admins have been told.")));
  }

  Future<void> _removeReply(DiscussionReply r) async {
    final sure = await confirmAction(context,
        title: 'Remove this reply?', text: 'Nobody will see it any more.', confirm: 'Remove');
    if (!sure || !mounted) return;
    final ok =
        await runWithToast(context, () => ref.read(communityRepositoryProvider).removeReply(widget.discussionId, r.id));
    if (ok) ref.invalidate(repliesProvider(widget.discussionId));
  }

  @override
  Widget build(BuildContext context) {
    final role = roleOf(ref);
    final manage = role?.canManageCommunity ?? false;
    final canPost = role?.canWrite ?? false;
    final repo = ref.read(communityRepositoryProvider);
    final found = ref.watch(discussionsProvider).valueOrNull?.where((d) => d.id == widget.discussionId);
    final d = (found == null || found.isEmpty) ? null : found.first;
    final replies = ref.watch(repliesProvider(widget.discussionId));

    return Scaffold(
      appBar: SubPageAppBar(
        title: const Text('Discussion'),
        actions: [
          if (d != null)
            IconButton(
              tooltip: 'Report',
              icon: const Icon(Icons.flag_outlined),
              onPressed: () => _report(),
            ),
          if (manage && d != null) ...[
            IconButton(
              tooltip: d.pinned ? 'Unpin' : 'Pin',
              icon: Icon(d.pinned ? Icons.push_pin : Icons.push_pin_outlined),
              onPressed: () => _toggle(() => repo.togglePin(d.id)),
            ),
            IconButton(
              tooltip: d.closed ? 'Reopen' : 'Close',
              icon: Icon(d.closed ? Icons.lock_open : Icons.lock_outline),
              onPressed: () => _toggle(() => repo.toggleClose(d.id)),
            ),
            IconButton(
              tooltip: 'Remove',
              icon: const Icon(Icons.delete_outline),
              onPressed: () => _remove(d),
            ),
          ],
        ],
      ),
      body: d == null
          ? const Center(child: CircularProgressIndicator())
          : Column(children: [
              Expanded(
                child: ListView(padding: const EdgeInsets.all(16), children: [
                  Text(d.title, style: Theme.of(context).textTheme.titleLarge),
                  const SizedBox(height: 4),
                  Text('${d.authorType == 'ADMIN' ? 'Admin' : 'Resident'} · ${dateTimeLabel(d.createdAt)}',
                      style: const TextStyle(color: AppColors.neutral500, fontSize: 12)),
                  const SizedBox(height: 8),
                  Text(d.body),
                  const SizedBox(height: 20),
                  Text('Replies', style: Theme.of(context).textTheme.titleMedium),
                  const SizedBox(height: 8),
                  AsyncBodyInline<List<DiscussionReply>>(
                    value: replies,
                    onRetry: () => ref.invalidate(repliesProvider(widget.discussionId)),
                    data: (list) => list.isEmpty
                        ? const Text('No replies yet.')
                        : Column(children: [
                            for (final r in list)
                              Card(
                                child: ListTile(
                                  title: Text(r.body),
                                  subtitle: Text(
                                      '${r.authorType == 'ADMIN' ? 'Admin' : 'Resident'} · ${dateTimeLabel(r.createdAt)}'),
                                  trailing: PopupMenuButton<String>(
                                    tooltip: 'Reply options',
                                    onSelected: (v) => v == 'report' ? _report(replyId: r.id) : _removeReply(r),
                                    itemBuilder: (_) => [
                                      const PopupMenuItem(value: 'report', child: Text('Report')),
                                      if (manage) const PopupMenuItem(value: 'remove', child: Text('Remove')),
                                    ],
                                  ),
                                ),
                              ),
                          ]),
                  ),
                ]),
              ),
              if (d.closed)
                const Padding(padding: EdgeInsets.all(12), child: Text('This discussion is closed.'))
              else if (canPost)
                SafeArea(
                  top: false,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 8, 8, 8),
                    child: Row(children: [
                      Expanded(
                        child: TextField(
                          controller: _reply,
                          minLines: 1,
                          maxLines: 3,
                          decoration: const InputDecoration(hintText: 'Write a reply'),
                        ),
                      ),
                      IconButton(onPressed: _busy ? null : _send, icon: const Icon(Icons.send)),
                    ]),
                  ),
                ),
            ]),
    );
  }
}
