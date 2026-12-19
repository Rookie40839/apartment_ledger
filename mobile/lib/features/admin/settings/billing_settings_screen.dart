import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/segmented_tabs.dart';
import '../accounting/accounting_repository.dart';
import '../../auth/session_provider.dart';
import 'billing_settings_validation.dart';
import 'settings_repository.dart';
import '../../../shared/chrome.dart';

const _lateFeeTypes = [('FLAT', 'Flat amount'), ('PERCENTAGE', 'Percentage of the bill')];

/// How the late fee reads in the read-only view, e.g. "₹200.00" or "1.50% of the bill".
String lateFeeLabel(BillingSettings s) {
  final v = s.lateFeeValue;
  if (v == null || v <= 0) return 'None';
  return s.isPercentage ? '${hundredthsText(v)}% of the bill' : formatPaise(v);
}

const _notSavedHint = 'Not saved yet. Bills cannot be generated until these settings are saved.';

class BillingSettingsScreen extends ConsumerStatefulWidget {
  const BillingSettingsScreen({super.key});

  @override
  ConsumerState<BillingSettingsScreen> createState() => _BillingSettingsScreenState();
}

class _BillingSettingsScreenState extends ConsumerState<BillingSettingsScreen> {
  int _tab = 0;

  @override
  Widget build(BuildContext context) {
    final canEdit = ref.watch(sessionProvider).valueOrNull?.role.canEditBillingSettings ?? false;
    // DS4 (ADM-10/11): settings, and the late-fee waiver log beside them.
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Billing settings')),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
          child: SegmentedTabs<int>(
            segments: const [(0, 'Settings'), (1, 'Waiver log')],
            selected: _tab,
            onChanged: (t) => setState(() => _tab = t),
          ),
        ),
        Expanded(
          child: _tab == 1
              ? const WaiverLog()
              : AsyncBody<BillingSettings>(
                  value: ref.watch(billingSettingsProvider),
                  onRetry: () => ref.invalidate(billingSettingsProvider),
                  data: (s) => canEdit ? _SettingsForm(initial: s) : _SettingsView(settings: s),
                ),
        ),
      ]),
    );
  }
}

/// DS4 (ADM-10): every late fee waived, newest first, with the reason given.
class WaiverLog extends ConsumerWidget {
  const WaiverLog({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final fmt = DateFormat('d MMM y');
    return AsyncBody<List<LateFeeWaiver>>(
      value: ref.watch(lateFeeWaiversProvider),
      onRetry: () => ref.invalidate(lateFeeWaiversProvider),
      data: (list) => RefreshIndicator(
        onRefresh: () => ref.refresh(lateFeeWaiversProvider.future),
        child: list.isEmpty
            ? ListView(
                physics: const AlwaysScrollableScrollPhysics(),
                children: const [
                  Padding(padding: EdgeInsets.all(32), child: Center(child: Text('No late fees have been waived.'))),
                ],
              )
            : ListView.builder(
                physics: const AlwaysScrollableScrollPhysics(),
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 16),
                itemCount: list.length,
                itemBuilder: (_, i) {
                  final w = list[i];
                  return Card(
                    child: ListTile(
                      title: Text('${w.aptCode ?? 'Flat'} · ${fmt.format(w.createdAt)}'),
                      subtitle: Text(w.reason),
                      trailing: AmountText(w.amountPaise, fontSize: 15, fontWeight: FontWeight.w600, alwaysShowPaise: true),
                    ),
                  );
                },
              ),
      ),
    );
  }
}

class _SettingsView extends ConsumerWidget {
  const _SettingsView({required this.settings});
  final BillingSettings settings;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = settings;
    final from = s.lateFeeEffectiveFrom;
    return RefreshIndicator(
      onRefresh: () => ref.refresh(billingSettingsProvider.future),
      // DS4 (ADM-11): the read-only settings as one card.
      child: ListView(physics: const AlwaysScrollableScrollPhysics(), padding: const EdgeInsets.all(16), children: [
        if (!s.saved) const ListTile(leading: Icon(Icons.info_outline), title: Text(_notSavedHint)),
        const EyebrowLabel('Billing and late fees'),
        const SizedBox(height: 8),
        Card(
          child: Column(children: [
            ListTile(title: const Text('Monthly maintenance'), subtitle: Text(formatPaise(s.maintenancePaise))),
            const Divider(height: 1),
            ListTile(title: const Text('Due day'), subtitle: Text('Day ${s.dueDay} of each month')),
            const Divider(height: 1),
            ListTile(title: const Text('Late fee'), subtitle: Text(lateFeeLabel(s))),
            const Divider(height: 1),
            ListTile(
              title: const Text('Late fee effective from'),
              subtitle: Text(from == null ? 'Not set' : DateFormat('d MMM y').format(from)),
            ),
          ]),
        ),
      ]),
    );
  }
}

class _SettingsForm extends ConsumerStatefulWidget {
  const _SettingsForm({required this.initial});
  final BillingSettings initial;
  @override
  ConsumerState<_SettingsForm> createState() => _SettingsFormState();
}

class _SettingsFormState extends ConsumerState<_SettingsForm> {
  late final _maintenance = TextEditingController(
      text: widget.initial.maintenancePaise > 0 ? hundredthsText(widget.initial.maintenancePaise) : '');
  late final _dueDay = TextEditingController(text: '${widget.initial.dueDay}');
  late final _lateFee = TextEditingController(
      text: widget.initial.lateFeeValue == null ? '' : hundredthsText(widget.initial.lateFeeValue!));
  late String _type = _lateFeeTypes.any((t) => t.$1 == widget.initial.lateFeeType) ? widget.initial.lateFeeType : 'FLAT';
  late DateTime? _from = widget.initial.lateFeeEffectiveFrom;
  late bool _saved = widget.initial.saved;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _maintenance.dispose();
    _dueDay.dispose();
    _lateFee.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
        context: context, initialDate: _from ?? now, firstDate: DateTime(2020), lastDate: DateTime(now.year + 5));
    if (picked != null) setState(() => _from = picked);
  }

  Future<void> _save() async {
    if (_busy) return;
    final check = validateBillingSettings(
      maintenanceText: _maintenance.text,
      dueDayText: _dueDay.text,
      lateFeeType: _type,
      lateFeeText: _lateFee.text,
      lateFeeEffectiveFrom: _from,
    );
    if (check.error != null) {
      setState(() => _error = check.error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final saved = await ref.read(settingsRepositoryProvider).saveBillingSettings(check.settings!);
      if (!mounted) return;
      setState(() {
        _saved = saved.saved;
        _from = saved.lateFeeEffectiveFrom;
      });
      ScaffoldMessenger.of(context)
          .showSnackBar(SnackBar(content: Text(['Settings saved.', if (saved.message != null) saved.message!].join(' '))));
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final percentage = _type == 'PERCENTAGE';
    return ListView(padding: const EdgeInsets.all(16), children: [
      if (!_saved)
        const Padding(padding: EdgeInsets.only(bottom: 12), child: Text(_notSavedHint)),
      TextField(
        controller: _maintenance,
        enabled: !_busy,
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        decoration: const InputDecoration(labelText: 'Monthly maintenance (₹)'),
      ),
      const SizedBox(height: 12),
      TextField(
        controller: _dueDay,
        enabled: !_busy,
        keyboardType: TextInputType.number,
        decoration: const InputDecoration(labelText: 'Due day of the month (1 to 28)'),
      ),
      const SizedBox(height: 12),
      InputDecorator(
        decoration: const InputDecoration(labelText: 'Late fee type'),
        child: DropdownButtonHideUnderline(
          child: DropdownButton<String>(
            isExpanded: true,
            value: _type,
            items: [for (final (v, l) in _lateFeeTypes) DropdownMenuItem(value: v, child: Text(l))],
            onChanged: _busy ? null : (v) => setState(() => _type = v ?? _type),
          ),
        ),
      ),
      const SizedBox(height: 12),
      TextField(
        controller: _lateFee,
        enabled: !_busy,
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        decoration: InputDecoration(
          labelText: percentage ? 'Late fee (% of the bill)' : 'Late fee (₹)',
          helperText: 'Leave empty for no late fee.',
        ),
      ),
      const SizedBox(height: 12),
      ListTile(
        contentPadding: EdgeInsets.zero,
        title: const Text('Late fee effective from (optional)'),
        subtitle: Text(_from == null ? 'Not set' : DateFormat('d MMM y').format(_from!)),
        onTap: _busy ? null : _pickDate,
        trailing: _from == null
            ? const Icon(Icons.calendar_today_outlined)
            : IconButton(
                tooltip: 'Clear date',
                icon: const Icon(Icons.clear),
                onPressed: _busy ? null : () => setState(() => _from = null),
              ),
      ),
      const SizedBox(height: 16),
      if (_error != null)
        Padding(
          padding: const EdgeInsets.only(bottom: 12),
          child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
        ),
      FilledButton(
        onPressed: _busy ? null : _save,
        child: _busy
            ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
            : const Text('Save'),
      ),
    ]);
  }
}
