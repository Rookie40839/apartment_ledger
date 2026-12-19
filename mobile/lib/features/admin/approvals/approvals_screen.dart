import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import 'approvals_repository.dart';
import '../../../shared/chrome.dart';

/// Registrations that failed the location check (FT5). SUPER_ADMIN and ADMIN approve or reject;
/// any other role sees the list without the buttons (the server refuses them anyway).
class ApprovalsScreen extends ConsumerWidget {
  const ApprovalsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canDecide = ref.watch(sessionProvider).valueOrNull?.role.canApproveRegistrations ?? false;
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Approvals')),
      body: AsyncBody<List<PendingRegistration>>(
        value: ref.watch(pendingApprovalsProvider),
        onRetry: () => ref.invalidate(pendingApprovalsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () => ref.refresh(pendingApprovalsProvider.future),
          child: list.isEmpty
              ? ListView(physics: const AlwaysScrollableScrollPhysics(), children: const [
                  Padding(padding: EdgeInsets.all(24), child: Center(child: Text('No registrations are waiting.'))),
                ])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.all(12),
                  itemCount: list.length,
                  itemBuilder: (_, i) => _PendingCard(p: list[i], canDecide: canDecide),
                ),
        ),
      ),
    );
  }
}

class _PendingCard extends ConsumerStatefulWidget {
  const _PendingCard({required this.p, required this.canDecide});
  final PendingRegistration p;
  final bool canDecide;

  @override
  ConsumerState<_PendingCard> createState() => _PendingCardState();
}

class _PendingCardState extends ConsumerState<_PendingCard> {
  bool _busy = false;

  Future<void> _run(Future<void> Function() action, String done) async {
    setState(() => _busy = true);
    try {
      await action();
      ref.invalidate(pendingApprovalsProvider);
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
    } on ApiError catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _approve() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text('Approve ${widget.p.fullName}?'),
        content: const Text('They can sign in straight away and will get an email.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(c, true), child: const Text('Approve')),
        ],
      ),
    );
    if (ok != true) return;
    await _run(() => ref.read(approvalsRepositoryProvider).approve(widget.p), 'Approved.');
  }

  Future<void> _reject() async {
    final reason = await showDialog<String>(context: context, builder: (_) => RejectDialog(name: widget.p.fullName));
    if (reason == null) return;
    await _run(() => ref.read(approvalsRepositoryProvider).reject(widget.p, reason), 'Rejected.');
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.p;
    final theme = Theme.of(context);
    final who = p.isResident ? 'Resident${p.aptCode == null ? '' : ' · ${p.aptCode}'}' : 'Staff · ${p.role ?? 'admin'}';
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(p.fullName, style: theme.textTheme.titleMedium),
          Text(who, style: theme.textTheme.bodySmall),
          const SizedBox(height: 4),
          Text(p.email),
          if (p.mobile != null) Text(p.mobile!),
          const SizedBox(height: 4),
          Row(children: [
            Icon(Icons.location_off_outlined, size: 16, color: theme.colorScheme.error),
            const SizedBox(width: 4),
            Expanded(child: Text(p.locationText, style: theme.textTheme.bodySmall)),
          ]),
          if (widget.canDecide) ...[
            const SizedBox(height: 8),
            Row(mainAxisAlignment: MainAxisAlignment.end, children: [
              OutlinedButton(onPressed: _busy ? null : _reject, child: const Text('Reject')),
              const SizedBox(width: 8),
              FilledButton(onPressed: _busy ? null : _approve, child: const Text('Approve')),
            ]),
          ],
        ]),
      ),
    );
  }
}

/// Asks for the rejection reason; pops with the reason, or null on cancel.
class RejectDialog extends StatefulWidget {
  const RejectDialog({super.key, required this.name});
  final String name;

  @override
  State<RejectDialog> createState() => _RejectDialogState();
}

class _RejectDialogState extends State<RejectDialog> {
  final _reason = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  void _submit() {
    final error = rejectionReasonError(_reason.text);
    if (error != null) {
      setState(() => _error = error);
      return;
    }
    Navigator.pop(context, _reason.text.trim());
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text('Reject ${widget.name}?'),
        content: TextField(
          controller: _reason,
          maxLines: 3,
          maxLength: 500,
          decoration: InputDecoration(labelText: 'Reason', errorText: _error),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
          FilledButton(onPressed: _submit, child: const Text('Reject')),
        ],
      );
}
