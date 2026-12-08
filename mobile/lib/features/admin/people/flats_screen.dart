import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../community/community_screen.dart' show runWithToast;
import 'invites_screen.dart';
import 'people_repository.dart';

/// Parses a floor typed by the user. Empty means "not set"; anything else must be a whole number.
({int? floor, bool ok}) parseFloor(String text) {
  final t = text.trim();
  if (t.isEmpty) return (floor: null, ok: true);
  final n = int.tryParse(t);
  return n == null ? (floor: null, ok: false) : (floor: n, ok: true);
}

const _statuses = [('OCCUPIED', 'Occupied'), ('PARTIAL', 'Partly occupied'), ('VACANT', 'Vacant')];

class FlatsScreen extends ConsumerWidget {
  const FlatsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Flats and residents')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => showDialog<void>(context: context, builder: (_) => const _AddFlatDialog()),
        icon: const Icon(Icons.add),
        label: const Text('Add flat'),
      ),
      body: AsyncBody<List<Flat>>(
        value: ref.watch(flatsProvider),
        onRetry: () => ref.invalidate(flatsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(flatsProvider);
            await ref.read(flatsProvider.future);
          },
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No flats yet. Add the first one.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 88),
                  itemCount: list.length,
                  itemBuilder: (_, i) {
                    final f = list[i];
                    final active = f.residents.where((r) => r.active).length;
                    return Card(
                      child: ListTile(
                        title: Text(f.label),
                        subtitle: Text('${f.floor == null ? '' : 'Floor ${f.floor} · '}'
                            '$active ${active == 1 ? 'resident' : 'residents'}'),
                        trailing: Text(f.status.toLowerCase(), style: const TextStyle(color: AppColors.neutral500)),
                        onTap: () => Navigator.of(context)
                            .push(MaterialPageRoute<void>(builder: (_) => FlatDetailScreen(flatId: f.id))),
                      ),
                    );
                  },
                ),
        ),
      ),
    );
  }
}

class _AddFlatDialog extends ConsumerStatefulWidget {
  const _AddFlatDialog();
  @override
  ConsumerState<_AddFlatDialog> createState() => _AddFlatDialogState();
}

class _AddFlatDialogState extends ConsumerState<_AddFlatDialog> {
  final _number = TextEditingController();
  final _block = TextEditingController();
  final _floor = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _number.dispose();
    _block.dispose();
    _floor.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_busy) return;
    final floor = parseFloor(_floor.text);
    if (_number.text.trim().isEmpty) {
      setState(() => _error = 'Enter the flat number.');
      return;
    }
    if (!floor.ok) {
      setState(() => _error = 'Floor must be a whole number.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(peopleRepositoryProvider).addFlat(
            flatNumber: _number.text.trim(),
            block: _block.text.trim().isEmpty ? null : _block.text.trim(),
            floor: floor.floor,
          );
      ref.invalidate(flatsProvider);
      if (mounted) Navigator.of(context).pop();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Add flat'),
      content: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          TextField(controller: _number, decoration: const InputDecoration(labelText: 'Flat number')),
          const SizedBox(height: 8),
          TextField(controller: _block, decoration: const InputDecoration(labelText: 'Block (optional)')),
          const SizedBox(height: 8),
          TextField(
              controller: _floor,
              keyboardType: TextInputType.number,
              decoration: const InputDecoration(labelText: 'Floor (optional)')),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
        ]),
      ),
      actions: [
        TextButton(onPressed: _busy ? null : () => Navigator.of(context).pop(), child: const Text('Cancel')),
        FilledButton(onPressed: _busy ? null : _save, child: const Text('Add')),
      ],
    );
  }
}

class FlatDetailScreen extends ConsumerWidget {
  const FlatDetailScreen({super.key, required this.flatId});
  final String flatId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Flat')),
      body: AsyncBody<List<Flat>>(
        value: ref.watch(flatsProvider),
        onRetry: () => ref.invalidate(flatsProvider),
        data: (all) {
          final found = all.where((f) => f.id == flatId);
          if (found.isEmpty) return const Center(child: Text('Flat not found.'));
          final f = found.first;
          return ListView(padding: const EdgeInsets.all(16), children: [
            Text(f.label, style: Theme.of(context).textTheme.headlineSmall),
            const SizedBox(height: 12),
            InputDecorator(
              decoration: const InputDecoration(labelText: 'Occupancy'),
              child: DropdownButtonHideUnderline(
                child: DropdownButton<String>(
                  isExpanded: true,
                  value: _statuses.any((s) => s.$1 == f.status) ? f.status : null,
                  items: [for (final (v, l) in _statuses) DropdownMenuItem(value: v, child: Text(l))],
                  onChanged: (v) async {
                    if (v == null || v == f.status) return;
                    final ok = await runWithToast(context, () => ref.read(peopleRepositoryProvider).setFlatStatus(f, v));
                    if (ok) ref.invalidate(flatsProvider);
                  },
                ),
              ),
            ),
            const SizedBox(height: 20),
            Text('Residents', style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 8),
            if (f.residents.isEmpty) const Text('No residents yet.', style: TextStyle(color: AppColors.neutral500)),
            for (final r in f.residents)
              Card(
                child: ListTile(
                  title: Text(r.fullName),
                  subtitle: Text([if (r.aptCode != null) r.aptCode!, if (r.email != null) r.email!, if (!r.active) 'inactive'].join(' · ')),
                  trailing: r.active
                      ? IconButton(
                          tooltip: 'Deactivate',
                          icon: const Icon(Icons.person_off_outlined),
                          onPressed: () => _deactivate(context, ref, f, r),
                        )
                      : null,
                ),
              ),
            const SizedBox(height: 12),
            OutlinedButton.icon(
              icon: const Icon(Icons.person_add_alt),
              label: const Text('Invite a resident'),
              onPressed: () => showCreateInvite(context, ref, presetFlatId: f.id),
            ),
          ]);
        },
      ),
    );
  }

  Future<void> _deactivate(BuildContext context, WidgetRef ref, Flat f, FlatResident r) async {
    final yes = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text('Deactivate ${r.fullName}?'),
        content: const Text('They will no longer be able to sign in. Their past bills and payments stay on record.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Deactivate')),
        ],
      ),
    );
    if (yes != true || !context.mounted) return;
    final ok = await runWithToast(context, () => ref.read(peopleRepositoryProvider).deactivateResident(f.id, r.id));
    if (ok) ref.invalidate(flatsProvider);
  }
}
