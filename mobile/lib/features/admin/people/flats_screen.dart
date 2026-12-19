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
import 'package:lucide_icons_flutter/lucide_icons.dart';
import '../../../shared/motion.dart';
import '../../../shared/segmented_tabs.dart';
import '../../../shared/stat_tile.dart';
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

/// DS4 (ADM-02): flats as a grid per block, coloured by status, and a residents list.
/// Tap a flat or a resident for the flat's page.
class FlatsScreen extends ConsumerStatefulWidget {
  const FlatsScreen({super.key});

  @override
  ConsumerState<FlatsScreen> createState() => _FlatsScreenState();
}

class _FlatsScreenState extends ConsumerState<FlatsScreen> {
  bool _residents = false;

  void _open(Flat f) =>
      Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => FlatDetailScreen(flatId: f.id)));

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: AsyncBody<List<Flat>>(
        value: ref.watch(flatsProvider),
        onRetry: () => ref.invalidate(flatsProvider),
        data: (list) {
          final blocks = flatsByBlock(list);
          int count(String s) => list.where((f) => f.status == s).length;
          final people = [
            for (final f in list)
              for (final r in f.residents) (f, r),
          ]..sort((a, b) => a.$2.fullName.toLowerCase().compareTo(b.$2.fullName.toLowerCase()));
          return RefreshIndicator(
            onRefresh: () async {
              ref.invalidate(flatsProvider);
              await ref.read(flatsProvider.future);
            },
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
              children: staggered([
                const PageHeader(
                  eyebrow: 'People · Admin',
                  title: 'Flats & residents',
                  subtitle: 'Flat registry and resident profiles. Search by apartment code.',
                ),
                const AdStrip(placement: AdPlacement.top, screen: 'RESIDENTS'),
                const SizedBox(height: 12),
                SegmentedTabs<bool>(
                  segments: const [(false, 'Flats'), (true, 'Residents')],
                  selected: _residents,
                  onChanged: (v) => setState(() => _residents = v),
                ),
                const SizedBox(height: 12),
                if (!_residents) ...[
                  IntrinsicHeight(
                    child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                      Expanded(child: StatTile(label: 'Occupied', value: StatCount(count('OCCUPIED')))),
                      const SizedBox(width: 10),
                      Expanded(child: StatTile(label: 'Vacant', value: StatCount(count('VACANT')))),
                      const SizedBox(width: 10),
                      Expanded(
                        child: StatTile(
                            label: 'Partly',
                            value: StatCount(count('PARTIAL'), color: const Color(0xFF9A6A10))),
                      ),
                    ]),
                  ),
                  const SizedBox(height: 12),
                  Wrap(spacing: 14, runSpacing: 6, children: [
                    for (final s in flatStatuses) _Legend(s),
                  ]),
                  const SizedBox(height: 12),
                  if (list.isEmpty)
                    const AppCard(child: Text('No flats yet. Add the first one.'))
                  else
                    for (final b in blocks.entries)
                      AppCard(
                        margin: const EdgeInsets.only(bottom: 12),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                          Row(children: [
                            Expanded(
                              child: Text(b.key,
                                  style: const TextStyle(
                                      fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
                            ),
                            Text(b.value.length == 1 ? '1 flat' : '${b.value.length} flats',
                                style: const TextStyle(
                                    fontFamily: AppFonts.mono, fontSize: 11, color: AppColors.textMuted)),
                          ]),
                          const SizedBox(height: 10),
                          GridView.count(
                            crossAxisCount: 6,
                            shrinkWrap: true,
                            physics: const NeverScrollableScrollPhysics(),
                            mainAxisSpacing: 6,
                            crossAxisSpacing: 6,
                            childAspectRatio: 0.92,
                            children: [for (final f in b.value) _FlatTile(f, onTap: () => _open(f))],
                          ),
                        ]),
                      ),
                  PressScale(
                    child: FilledButton.icon(
                      onPressed: () => showDialog<void>(context: context, builder: (_) => const _AddFlatDialog()),
                      style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(50)),
                      icon: const Icon(LucideIcons.plus, size: 18),
                      label: const Text('Add flat'),
                    ),
                  ),
                ] else ...[
                  SectionHeader('Residents', trailing: '${people.length}'),
                  if (people.isEmpty)
                    const AppCard(child: Text('No residents yet. Invite one from a flat.'))
                  else
                    AppCard(
                      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
                      child: Column(children: [
                        for (var i = 0; i < people.length; i++)
                          _ResidentRow(flat: people[i].$1, r: people[i].$2, divider: i > 0, onTap: () => _open(people[i].$1)),
                      ]),
                    ),
                ],
                const SizedBox(height: 12),
                const AdStrip(placement: AdPlacement.bottom, screen: 'RESIDENTS'),
              ]),
            ),
          );
        },
      ),
    );
  }
}

class _ResidentRow extends StatelessWidget {
  const _ResidentRow({required this.flat, required this.r, required this.divider, required this.onTap});
  final Flat flat;
  final FlatResident r;
  final bool divider;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final initials = r.fullName.trim().split(RegExp(r'\s+')).where((w) => w.isNotEmpty).take(2).map((w) => w[0]).join().toUpperCase();
    return InkWell(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 12),
        decoration: divider
            ? const BoxDecoration(border: Border(top: BorderSide(color: AppColors.border, width: 0.8)))
            : null,
        child: Row(children: [
          CircleAvatar(
            radius: 18,
            backgroundColor: AppColors.actionSoft,
            child: Text(initials, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: AppColors.forest)),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(r.fullName, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: AppColors.text)),
              const SizedBox(height: 2),
              Text('${flat.label}${r.aptCode == null ? '' : ' · ${r.aptCode}'}',
                  style: const TextStyle(fontFamily: AppFonts.mono, fontSize: 11.5, color: AppColors.textMuted)),
            ]),
          ),
          StatusPill(r.active ? 'Active' : (r.status.isEmpty ? 'Inactive' : _title(r.status)),
              tone: r.active ? PillTone.green : PillTone.grey),
        ]),
      ),
    );
  }
}

String _title(String s) => s.isEmpty ? s : s[0] + s.substring(1).toLowerCase().replaceAll('_', ' ');

/// The statuses in legend order, with their tile colours (background, text).
const flatStatuses = [
  ('OCCUPIED', 'Occupied', Color(0xFFE3F2EA), AppColors.forest),
  ('PARTIAL', 'Partly occupied', Color(0xFFFFF1D9), Color(0xFF7A5D12)),
  ('VACANT', 'Vacant', Color(0xFFF1F3F2), AppColors.textMuted),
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
  const _FlatTile(this.f, {required this.onTap});
  final Flat f;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final (bg, fg) = flatColors(f.status);
    final active = f.residents.where((r) => r.active).length;
    return PressScale(
      child: Material(
        color: bg,
        borderRadius: BorderRadius.circular(8),
        child: InkWell(
          borderRadius: BorderRadius.circular(8),
          onTap: onTap,
          child: Semantics(
            label: '${f.label}, ${f.status.toLowerCase()}, $active residents',
            excludeSemantics: true,
            child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
              FittedBox(
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 2),
                  child: Text(f.label,
                      style: TextStyle(fontFamily: AppFonts.mono, fontWeight: FontWeight.w500, fontSize: 11, color: fg)),
                ),
              ),
              const SizedBox(height: 2),
              Text(f.status == 'VACANT' && active == 0 ? 'Vacant' : '$active occ.',
                  style: TextStyle(fontSize: 9, color: fg.withValues(alpha: 0.75))),
            ]),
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
