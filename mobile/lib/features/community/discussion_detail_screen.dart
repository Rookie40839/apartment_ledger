import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import '../../shared/chrome.dart';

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
