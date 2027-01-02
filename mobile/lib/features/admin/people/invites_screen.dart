import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../community/community_screen.dart' show runWithToast;
import 'people_repository.dart';
import '../../../shared/chrome.dart';

const _roles = [
  ('RESIDENT', 'Resident'),
  ('ADMIN', 'Admin'),
  ('ACCOUNTANT', 'Accountant'),
  ('AUDITOR', 'Auditor'),
];

String roleLabel(String role) => _roles.where((r) => r.$1 == role).map((r) => r.$2).firstOrNull ?? role;

String inviteStatus(Invite i, DateTime now) => i.used ? 'Used' : (i.expired(now) ? 'Expired' : 'Pending');

class InvitesScreen extends ConsumerWidget {
  const InvitesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final now = DateTime.now();
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Invites')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => showCreateInvite(context, ref),
        icon: const Icon(Icons.add),
        label: const Text('Invite'),
      ),
      body: AsyncBody<List<Invite>>(
        value: ref.watch(invitesProvider),
        onRetry: () => ref.invalidate(invitesProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(invitesProvider);
            await ref.read(invitesProvider.future);
          },
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No invites yet.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 88),
                  itemCount: list.length,
                  itemBuilder: (_, i) {
                    final inv = list[i];
                    final status = inviteStatus(inv, now);
                    return Card(
                      child: ListTile(
                        title: Text(inv.email),
                        subtitle: Text([
                          roleLabel(inv.targetRole),
                          if (inv.flatNumber != null) 'Flat ${inv.flatNumber}',
                          status,
                          if (status == 'Pending' && inv.expiresAt != null) 'until ${DateFormat('d MMM').format(inv.expiresAt!.toLocal())}',
                        ].join(' · ')),
                        trailing: status == 'Pending'
                            ? IconButton(
                                tooltip: 'Revoke',
                                icon: const Icon(Icons.close),
                                onPressed: () async {
                                  final ok = await runWithToast(context, () => ref.read(peopleRepositoryProvider).revokeInvite(inv.id));
                                  if (ok) ref.invalidate(invitesProvider);
                                },
                              )
                            : null,
                      ),
                    );
                  },
                ),
        ),
      ),
    );
  }
}

/// Opens the invite form. [presetFlatId] fixes the flat and the role to Resident.
Future<void> showCreateInvite(BuildContext context, WidgetRef ref, {String? presetFlatId}) =>
    showDialog<void>(context: context, builder: (_) => _CreateInviteDialog(presetFlatId: presetFlatId));

class _CreateInviteDialog extends ConsumerStatefulWidget {
  const _CreateInviteDialog({this.presetFlatId});
  final String? presetFlatId;
  @override
  ConsumerState<_CreateInviteDialog> createState() => _CreateInviteDialogState();
}

class _CreateInviteDialogState extends ConsumerState<_CreateInviteDialog> {
  final _email = TextEditingController();
  late String _role = 'RESIDENT';
  late String? _flatId = widget.presetFlatId;
  bool _busy = false;
  String? _error;
  Invite? _created;

  @override
  void dispose() {
    _email.dispose();
    super.dispose();
  }

  Future<void> _create() async {
    if (_busy) return;
    final email = _email.text.trim();
    if (!email.contains('@')) {
      setState(() => _error = 'Enter a valid email address.');
      return;
    }
    if (_role == 'RESIDENT' && _flatId == null) {
      setState(() => _error = 'Choose the flat.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final inv = await ref
          .read(peopleRepositoryProvider)
          .createInvite(email: email, role: _role, flatId: _role == 'RESIDENT' ? _flatId : null);
      ref.invalidate(invitesProvider);
      if (mounted) setState(() => _created = inv);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final created = _created;
    if (created != null) {
      final token = created.rawToken ?? '';
      return AlertDialog(
        title: const Text('Invite created'),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Send this code to ${created.email}. They enter it in the app when they register. '
              'It works once and expires in 7 days. You will not be able to see it again.'),
          const SizedBox(height: 12),
          SelectableText(token, style: const TextStyle(fontFamily: 'monospace', fontSize: 15)),
        ]),
        actions: [
          TextButton(
            onPressed: () async {
              final messenger = ScaffoldMessenger.of(context);
              await Clipboard.setData(ClipboardData(text: token));
              messenger.showSnackBar(const SnackBar(content: Text('Code copied.')));
            },
            child: const Text('Copy code'),
          ),
          FilledButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Done')),
        ],
      );
    }
    final flatsValue = ref.watch(flatsProvider);
    final flats = flatsValue.valueOrNull ?? const <Flat>[];
    return AlertDialog(
      title: const Text('Invite someone'),
      content: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          TextField(
              controller: _email, keyboardType: TextInputType.emailAddress, decoration: const InputDecoration(labelText: 'Email')),
          const SizedBox(height: 12),
          InputDecorator(
            decoration: const InputDecoration(labelText: 'Role'),
            child: DropdownButtonHideUnderline(
              child: DropdownButton<String>(
                isExpanded: true,
                value: _role,
                items: [for (final (v, l) in _roles) DropdownMenuItem(value: v, child: Text(l))],
                onChanged: widget.presetFlatId != null ? null : (v) => setState(() => _role = v ?? _role),
              ),
            ),
          ),
          if (_role == 'RESIDENT') ...[
            const SizedBox(height: 12),
            InputDecorator(
              decoration: const InputDecoration(labelText: 'Flat'),
              child: DropdownButtonHideUnderline(
                child: DropdownButton<String>(
                  isExpanded: true,
                  value: flats.any((f) => f.id == _flatId) ? _flatId : null,
                  hint: const Text('Choose'),
                  items: [for (final f in flats) DropdownMenuItem(value: f.id, child: Text(f.label))],
                  onChanged: widget.presetFlatId != null ? null : (v) => setState(() => _flatId = v),
                ),
              ),
            ),
            // An empty list says why, instead of a field that does not open.
            if (flats.isEmpty && !flatsValue.isLoading) ...[
              const SizedBox(height: 6),
              if (flatsValue.hasError)
                TextButton(
                  onPressed: () => ref.invalidate(flatsProvider),
                  child: const Text('The flats did not load. Try again'),
                )
              else
                const Text('No flats have been added yet. Add them under Residents first.',
                    style: TextStyle(color: AppColors.neutral500, fontSize: 12)),
            ],
          ],
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          const SizedBox(height: 4),
          const Align(
            alignment: Alignment.centerLeft,
            child: Text('The invite is not emailed. You get a code to send yourself.',
                style: TextStyle(color: AppColors.neutral500, fontSize: 12)),
          ),
        ]),
      ),
      actions: [
        TextButton(onPressed: _busy ? null : () => Navigator.of(context).pop(), child: const Text('Cancel')),
        FilledButton(onPressed: _busy ? null : _create, child: const Text('Create')),
      ],
    );
  }
}
