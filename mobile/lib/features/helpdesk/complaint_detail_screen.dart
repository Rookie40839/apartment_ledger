import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'complaints_screen.dart';
import 'helpdesk_repository.dart';
import '../../shared/chrome.dart';

class ComplaintDetailScreen extends ConsumerWidget {
  const ComplaintDetailScreen({super.key, required this.complaintId});
  final String complaintId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Complaint')),
      body: AsyncBody<List<Complaint>>(
        value: ref.watch(complaintsProvider),
        onRetry: () => ref.invalidate(complaintsProvider),
        data: (list) {
          final found = list.where((c) => c.id == complaintId);
          if (found.isEmpty) return const Center(child: Text('Complaint not found.'));
          return _Detail(complaint: found.first);
        },
      ),
    );
  }
}

class _Detail extends ConsumerStatefulWidget {
  const _Detail({required this.complaint});
  final Complaint complaint;
  @override
  ConsumerState<_Detail> createState() => _DetailState();
}

class _DetailState extends ConsumerState<_Detail> {
  final _comment = TextEditingController();
  bool _busy = false;

  @override
  void dispose() {
    _comment.dispose();
    super.dispose();
  }

  Future<void> _run(Future<void> Function() action, {required String failure}) async {
    if (_busy) return;
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await action();
    } on ApiError catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message.isEmpty ? failure : e.message)));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _send() async {
    final text = _comment.text.trim();
    if (text.isEmpty) return;
    await _run(() async {
      await ref.read(helpdeskRepositoryProvider).comment(widget.complaint.id, text);
      _comment.clear();
      ref.invalidate(timelineProvider(widget.complaint.id));
    }, failure: 'Could not send your message.');
  }

  Future<void> _reopen() async {
    final note = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Reopen this complaint?'),
        content: TextField(
          controller: note,
          minLines: 2,
          maxLines: 4,
          decoration: const InputDecoration(labelText: 'What is still wrong?'),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Reopen')),
        ],
      ),
    );
    final text = note.text.trim();
    note.dispose();
    if (ok != true) return;
    await _run(() async {
      await ref.read(helpdeskRepositoryProvider).reopen(widget.complaint.id, text);
      ref.invalidate(complaintsProvider);
      ref.invalidate(timelineProvider(widget.complaint.id));
    }, failure: 'Could not reopen the complaint.');
  }

  @override
  Widget build(BuildContext context) {
    final c = widget.complaint;
    final timeline = ref.watch(timelineProvider(c.id));
    final photos = ref.watch(attachmentsProvider(c.id)).valueOrNull ?? const <ComplaintAttachment>[];
    return Column(children: [
      Expanded(
        child: RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(complaintsProvider);
            ref.invalidate(timelineProvider(c.id));
            await ref.read(timelineProvider(c.id).future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.all(16),
            children: [
              Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                Text(c.ticketId ?? '', style: const TextStyle(color: AppColors.neutral500)),
                ComplaintStatusChip(c.status),
              ]),
              const SizedBox(height: 8),
              Text(c.title, style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: 8),
              Text(c.description),
              if (photos.isNotEmpty) ...[
                const SizedBox(height: 12),
                SizedBox(
                  height: 96,
                  child: ListView(scrollDirection: Axis.horizontal, children: [
                    for (final p in photos)
                      Padding(
                        padding: const EdgeInsets.only(right: 8),
                        child: ClipRRect(
                          borderRadius: BorderRadius.circular(8),
                          child: Image.network(p.url,
                              width: 96, height: 96, fit: BoxFit.cover,
                              errorBuilder: (_, __, ___) => const SizedBox(
                                  width: 96, height: 96, child: Icon(Icons.broken_image_outlined))),
                        ),
                      ),
                  ]),
                ),
              ],
              if (c.resolutionNotes != null && c.resolutionNotes!.isNotEmpty) ...[
                const SizedBox(height: 12),
                Card(child: Padding(padding: const EdgeInsets.all(12), child: Text('Resolution: ${c.resolutionNotes}'))),
              ],
              if (canReopen(c, DateTime.now())) ...[
                const SizedBox(height: 12),
                OutlinedButton(onPressed: _busy ? null : _reopen, child: const Text('Reopen')),
              ],
              const SizedBox(height: 20),
              Text('Updates', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 8),
              AsyncBodyInline<List<TimelineEntry>>(
                value: timeline,
                onRetry: () => ref.invalidate(timelineProvider(c.id)),
                data: (entries) => Column(children: [for (final e in entries) _TimelineTile(e)]),
              ),
            ],
          ),
        ),
      ),
      if (c.status == 'CLOSED') // the server takes no comments on it, and nobody would look
        const Padding(padding: EdgeInsets.all(12), child: Text('This complaint is closed.'))
      else
        SafeArea(
          top: false,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 8, 8, 8),
            child: Row(children: [
              Expanded(
                child: TextField(
                  controller: _comment,
                  minLines: 1,
                  maxLines: 3,
                  decoration: const InputDecoration(hintText: 'Write a message'),
                ),
              ),
              IconButton(onPressed: _busy ? null : _send, icon: const Icon(Icons.send)),
            ]),
          ),
        ),
    ]);
  }
}

class _TimelineTile extends StatelessWidget {
  const _TimelineTile(this.e);
  final TimelineEntry e;

  @override
  Widget build(BuildContext context) {
    final mine = e.actorType == 'RESIDENT';
    final title = switch (e.action) {
      'COMMENT' => mine ? 'You' : 'Admin',
      'STATUS_CHANGE' => e.newStatus == null ? 'Status updated' : 'Status: ${e.newStatus!.replaceAll('_', ' ').toLowerCase()}',
      'ASSIGNMENT' => 'Assigned',
      _ => e.action.replaceAll('_', ' ').toLowerCase(),
    };
    return Card(
      child: ListTile(
        title: Text(title),
        subtitle: (e.note == null || e.note!.isEmpty) ? null : Text(e.note!),
        trailing: Text(shortDate(e.createdAt), style: const TextStyle(color: AppColors.neutral500, fontSize: 12)),
      ),
    );
  }
}
