import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../community/community_screen.dart' show runWithToast;
import '../../resident/dues/dues_screen.dart' show monthLabel;
import '../../auth/session_provider.dart';
import '../billing/special_charge.dart';
import 'invites_screen.dart';
import 'people_repository.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/dark_pill_fab.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/page_header.dart';
import '../../../shared/chrome.dart';

/// Parses a floor typed by the user. Empty means "not set"; anything else must be a whole number.
({int? floor, bool ok}) parseFloor(String text) {
  final t = text.trim();
  if (t.isEmpty) return (floor: null, ok: true);
  final n = int.tryParse(t);
  return n == null ? (floor: null, ok: false) : (floor: n, ok: true);
}

const _statuses = [('OCCUPIED', 'Occupied'), ('PARTIAL', 'Partly occupied'), ('VACANT', 'Vacant')];

/// W5: the flat's own monthly amount: what applies now, every change, and a form for the next one.
class FlatBillingSection extends ConsumerStatefulWidget {
  const FlatBillingSection({super.key, required this.flatId});
  final String flatId;
  @override
  ConsumerState<FlatBillingSection> createState() => _FlatBillingSectionState();
}

class _FlatBillingSectionState extends ConsumerState<FlatBillingSection> {
  final _amount = TextEditingController();
  DateTime _month = DateTime(DateTime.now().year, DateTime.now().month);
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _amount.dispose();
    super.dispose();
  }

  Future<void> _pickMonth() async {
    final d = await showDatePicker(
      context: context,
      initialDate: _month,
      firstDate: DateTime(DateTime.now().year, DateTime.now().month - 2),
      lastDate: DateTime(DateTime.now().year + 2, 12, 31),
      helpText: 'Any day in the first month it applies',
    );
    if (d != null) setState(() => _month = DateTime(d.year, d.month));
  }

  Future<void> _run(Future<void> Function() action, String done) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
      _amount.clear();
      ref.invalidate(flatBillingProvider(widget.flatId));
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save() async {
    if (_busy) return;
    final paise = parseRupeesToPaise(_amount.text);
    if (paise == null || paise <= 0) {
      setState(() => _error = 'Enter an amount in rupees greater than zero, with at most 2 decimals.');
      return;
    }
    await _run(
      () => ref.read(peopleRepositoryProvider)
          .setFlatBilling(widget.flatId, customAmountPaise: paise, effectiveFrom: firstOfMonth(_month)),
      'Custom amount saved.',
    );
  }

  Future<void> _clear() async {
    if (_busy) return;
    final from = firstOfMonth(_month);
    await _run(() => ref.read(peopleRepositoryProvider).clearFlatBilling(widget.flatId, from: from),
        'Society default from ${monthLabel(from)}.');
  }

  static String _amountOf(FlatBilling c) =>
      c.customAmountPaise == null ? 'Society default' : formatPaise(c.customAmountPaise!);

  @override
  Widget build(BuildContext context) {
    return AsyncBodyInline<List<FlatBilling>>(
      value: ref.watch(flatBillingProvider(widget.flatId)),
      onRetry: () => ref.invalidate(flatBillingProvider(widget.flatId)),
      data: (changes) {
        final started = changes.where((c) => !c.upcoming);
        final now = started.isEmpty ? null : started.last.customAmountPaise;
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Text('Maintenance amount', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 4),
          Text(now == null
              ? 'Uses the society default. Set an amount to bill this flat differently.'
              : 'This month the flat pays its own amount, ${formatPaise(now)}.'),
          for (final c in changes)
            ListTile(
              dense: true,
              contentPadding: EdgeInsets.zero,
              title: Text('From ${monthLabel(c.effectiveFrom)}'),
              subtitle: Text(_amountOf(c)),
              trailing: c.upcoming
                  ? TextButton(
                      onPressed: _busy
                          ? null
                          : () => _run(
                              () => ref.read(peopleRepositoryProvider).cancelFlatBilling(widget.flatId, c.effectiveFrom),
                              'Change cancelled.'),
                      child: const Text('Cancel change'),
                    )
                  : null,
            ),
          const SizedBox(height: 8),
          TextField(
            key: const ValueKey('flat-amount'),
            controller: _amount,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: const InputDecoration(labelText: 'New monthly amount (₹)'),
          ),
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: const Text('Starting from'),
            subtitle: Text(monthLabel(firstOfMonth(_month))),
            trailing: const Icon(Icons.calendar_month_outlined),
            onTap: _busy ? null : _pickMonth,
          ),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          Row(children: [
            if (changes.isNotEmpty) TextButton(onPressed: _busy ? null : _clear, child: const Text('Use default')),
            const Spacer(),
            FilledButton(onPressed: _busy ? null : _save, child: const Text('Save amount')),
          ]),
        ]);
      },
    );
  }
}

/// DS4 (ADM-02): flats as a grid per block, coloured by status. Tap a flat for its residents.
class FlatsScreen extends ConsumerWidget {
  const FlatsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      floatingActionButton: DarkPillFab(
        label: 'Add flat',
        onPressed: () => showDialog<void>(context: context, builder: (_) => const _AddFlatDialog()),
      ),
      body: AsyncBody<List<Flat>>(
        value: ref.watch(flatsProvider),
        onRetry: () => ref.invalidate(flatsProvider),
        data: (list) {
          final blocks = flatsByBlock(list);
          final occupied = list.where((f) => f.status == 'OCCUPIED').length;
          return RefreshIndicator(
            onRefresh: () async {
              ref.invalidate(flatsProvider);
              await ref.read(flatsProvider.future);
            },
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 96),
              children: [
                const AdStrip(placement: AdPlacement.top, screen: 'RESIDENTS'),
                const SizedBox(height: 6),
                PageHeader(
                  title: 'Flats and residents',
                  subtitle: list.isEmpty ? null : '${list.length} flats · $occupied occupied',
                ),
                if (list.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(top: 60),
                    child: Center(child: Text('No flats yet. Add the first one.')),
                  )
                else ...[
                  Wrap(spacing: 14, runSpacing: 6, children: [
                    for (final s in flatStatuses) _Legend(s),
                  ]),
                  for (final b in blocks.entries) ...[
                    Padding(padding: const EdgeInsets.only(top: 18, bottom: 8), child: EyebrowLabel(b.key)),
                    GridView.count(
                      crossAxisCount: 4,
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      mainAxisSpacing: 8,
                      crossAxisSpacing: 8,
                      childAspectRatio: 1.1,
                      children: [for (final f in b.value) _FlatTile(f)],
                    ),
                  ],
                ],
              ],
            ),
          );
        },
      ),
    );
  }
}

/// The statuses in legend order, with their tile colours (background, text).
const flatStatuses = [
  ('OCCUPIED', 'Occupied', AppColors.actionSoft, AppColors.forest),
  ('PARTIAL', 'Partly occupied', AppColors.warningSoft, Color(0xFF7A5D12)),
  ('VACANT', 'Vacant', AppColors.surface, AppColors.textMuted),
];

(Color, Color) flatColors(String status) {
  for (final s in flatStatuses) {
    if (s.$1 == status) return (s.$3, s.$4);
  }
  return (AppColors.surface, AppColors.textMuted);
}

/// Flats grouped by block ("Block A", ..., then "No block"), each sorted by flat number
/// numerically where possible ("2" before "10").
Map<String, List<Flat>> flatsByBlock(List<Flat> flats) {
  final groups = <String, List<Flat>>{};
  for (final f in flats) {
    final b = f.block?.trim() ?? '';
    groups.putIfAbsent(b, () => []).add(f);
  }
  int cmp(Flat a, Flat b) {
    final na = int.tryParse(a.flatNumber), nb = int.tryParse(b.flatNumber);
    if (na != null && nb != null && na != nb) return na.compareTo(nb);
    return a.flatNumber.compareTo(b.flatNumber);
  }
  final keys = groups.keys.toList()
    ..sort((a, b) => a.isEmpty ? 1 : (b.isEmpty ? -1 : a.compareTo(b)));
  return {for (final k in keys) (k.isEmpty ? 'No block' : 'Block $k'): groups[k]!..sort(cmp)};
}

class _Legend extends StatelessWidget {
  const _Legend(this.s);
  final (String, String, Color, Color) s;

  @override
  Widget build(BuildContext context) => Row(mainAxisSize: MainAxisSize.min, children: [
        Container(
          width: 12,
          height: 12,
          decoration: BoxDecoration(
            color: s.$3,
            border: Border.all(color: AppColors.border),
            borderRadius: BorderRadius.circular(3),
          ),
        ),
        const SizedBox(width: 6),
        Text(s.$2, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
      ]);
}

class _FlatTile extends StatelessWidget {
  const _FlatTile(this.f);
  final Flat f;

  @override
  Widget build(BuildContext context) {
    final (bg, fg) = flatColors(f.status);
    final active = f.residents.where((r) => r.active).length;
    return Material(
      color: bg,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadii.button),
        side: const BorderSide(color: AppColors.border),
      ),
      child: InkWell(
        customBorder: RoundedRectangleBorder(borderRadius: BorderRadius.circular(AppRadii.button)),
        onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => FlatDetailScreen(flatId: f.id))),
        child: Semantics(
          label: '${f.label}, ${f.status.toLowerCase()}, $active residents',
          excludeSemantics: true,
          child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
            Text(f.flatNumber, style: TextStyle(fontWeight: FontWeight.w700, fontSize: 15, color: fg)),
            const SizedBox(height: 2),
            Row(mainAxisSize: MainAxisSize.min, children: [
              Icon(Icons.person_outline, size: 12, color: fg),
              Text('$active', style: TextStyle(fontSize: 11, color: fg)),
            ]),
          ]),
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
      appBar: SubPageAppBar(title: const Text('Flat')),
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
            FlatBillingSection(flatId: f.id),
            if (ref.watch(sessionProvider).valueOrNull?.role.canAddSpecialCharge ?? false) ...[
              const SizedBox(height: 8),
              OutlinedButton.icon(
                icon: const Icon(Icons.receipt_long_outlined),
                label: const Text('Add special charge'),
                onPressed: () async {
                  final added = await showDialog<bool>(
                    context: context,
                    builder: (_) => SpecialChargeDialog(flatId: f.id, flatLabel: f.label),
                  );
                  if (added == true && context.mounted) {
                    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Special charge added.')));
                  }
                },
              ),
            ],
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
