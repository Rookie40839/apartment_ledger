import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../helpdesk/complaints_screen.dart' show ComplaintStatusChip, shortDate;
import '../../helpdesk/helpdesk_repository.dart';
import 'admin_helpdesk_repository.dart';
import '../../../shared/chrome.dart';

class AdminComplaintScreen extends ConsumerWidget {
  const AdminComplaintScreen({super.key, required this.complaintId});
  final String complaintId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Complaint')),
      body: AsyncBody<List<Complaint>>(
        value: ref.watch(adminComplaintsProvider),
        onRetry: () => ref.invalidate(adminComplaintsProvider),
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

  Future<void> _refresh() async {
    final id = widget.complaint.id;
    ref.invalidate(adminComplaintsProvider);
    ref.invalidate(adminTimelineProvider(id));
    await ref.read(adminTimelineProvider(id).future);
  }

  Future<void> _send() async {
    final text = _comment.text.trim();
    if (text.isEmpty || _busy) return;
    setState(() => _busy = true);
    try {
      final ok = await runWithToast(context, () => ref.read(adminHelpdeskRepositoryProvider).comment(widget.complaint.id, text));
      if (ok) {
        _comment.clear();
        await _refresh();
      }
    } on ApiError {
      // The timeline refresh failed; the pull-to-refresh will retry it.
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _changeStatus(String from, String status, String label) async {
    if (_busy) return;
    final needsNote = statusNeedsNote(from, status);
    final noteLabel = status == 'RESOLVED' ? 'Resolution note' : 'Why are you closing it?';
    final v = await promptFields(
      context,
      title: label,
      labels: [needsNote ? noteLabel : 'Note (optional)'],
      maxLines: const [3],
      confirm: 'Confirm',
    );
    if (v == null || !mounted) return;
    if (needsNote && v[0].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text(status == 'RESOLVED' ? 'Add a resolution note.' : 'Add a reason for closing.')));
      return;
    }
    setState(() => _busy = true);
    try {
      final ok = await runWithToast(
          context, () => ref.read(adminHelpdeskRepositoryProvider).setStatus(widget.complaint.id, status, v[0].isEmpty ? null : v[0]));
      if (ok) await _refresh();
    } on ApiError {
      // Refresh failed after the change succeeded; pull-to-refresh will retry.
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _assign(List<Assignee> staff) async {
    if (_busy) return;
    final current = widget.complaint.assignedTo;
    // '' means "unassign"; null means the sheet was dismissed.
    final picked = await showModalBottomSheet<String>(
      context: context,
      builder: (ctx) => SafeArea(
        child: ListView(shrinkWrap: true, children: [
          for (final a in staff)
            ListTile(
              title: Text(a.fullName),
              subtitle: Text(a.role.replaceAll('_', ' ').toLowerCase()),
              trailing: a.id == current ? const Icon(Icons.check) : null,
              onTap: () => Navigator.pop(ctx, a.id),
            ),
          if (current != null)
            ListTile(
              leading: const Icon(Icons.person_off_outlined),
              title: const Text('Unassign'),
              onTap: () => Navigator.pop(ctx, ''),
            ),
        ]),
      ),
    );
    if (picked == null || !mounted || picked == current) return;
    setState(() => _busy = true);
    try {
      final ok = await runWithToast(context,
          () => ref.read(adminHelpdeskRepositoryProvider).assign(widget.complaint.id, picked.isEmpty ? null : picked));
      if (ok) await _refresh();
    } on ApiError {
      // The change went through; the refresh failed and pull-to-refresh will retry it.
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final c = widget.complaint;
    final canAct = ref.watch(sessionProvider).valueOrNull?.role.canManageCommunity ?? false;
    final timeline = ref.watch(adminTimelineProvider(c.id));
    final staff = canAct ? ref.watch(adminAssigneesProvider).valueOrNull : null;
    final assignee = staff?.where((a) => a.id == c.assignedTo).firstOrNull;
    final photos = ref.watch(adminAttachmentsProvider(c.id)).valueOrNull ?? const <ComplaintAttachment>[];
    return Column(children: [
      Expanded(
        child: RefreshIndicator(
          onRefresh: _refresh,
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.all(16),
            children: [
              Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                Text('${c.aptCode ?? 'Flat'} · ${c.ticketId ?? ''}', style: const TextStyle(color: AppColors.neutral500)),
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
                              width: 96,
                              height: 96,
                              fit: BoxFit.cover,
                              errorBuilder: (_, __, ___) =>
                                  const SizedBox(width: 96, height: 96, child: Icon(Icons.broken_image_outlined))),
                        ),
                      ),
                  ]),
                ),
              ],
              if (c.resolutionNotes != null && c.resolutionNotes!.isNotEmpty) ...[
                const SizedBox(height: 12),
                Card(child: Padding(padding: const EdgeInsets.all(12), child: Text('Resolution: ${c.resolutionNotes}'))),
              ],
              if (canAct && staff != null) ...[
                const SizedBox(height: 12),
                Row(children: [
                  Expanded(
                    child: Text(
                      c.assignedTo == null ? 'Unassigned' : 'Assigned to ${assignee?.fullName ?? 'another admin'}',
                      style: const TextStyle(color: AppColors.neutral500),
                    ),
                  ),
                  TextButton(
                    onPressed: _busy || staff.isEmpty ? null : () => _assign(staff),
                    child: Text(c.assignedTo == null ? 'Assign' : 'Reassign'),
                  ),
                ]),
              ],
              if (canAct) ...[
                const SizedBox(height: 12),
                Wrap(spacing: 8, children: [
                  for (final (status, label) in nextStatuses(c.status))
                    OutlinedButton(onPressed: _busy ? null : () => _changeStatus(c.status, status, label), child: Text(label)),
                ]),
              ],
              const SizedBox(height: 20),
              Text('Updates', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 8),
              AsyncBodyInline<List<TimelineEntry>>(
                value: timeline,
                onRetry: () => ref.invalidate(adminTimelineProvider(c.id)),
                data: (entries) => Column(children: [for (final e in entries) _TimelineTile(e)]),
              ),
            ],
          ),
        ),
      ),
      if (canAct)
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
                  decoration: const InputDecoration(hintText: 'Reply to the resident'),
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
    final fromResident = e.actorType == 'RESIDENT';
    final title = switch (e.action) {
      'COMMENT' => fromResident ? 'Resident' : 'Admin',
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
