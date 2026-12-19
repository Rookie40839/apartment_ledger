import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/async_body.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/segmented_tabs.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../accounting/accounting_repository.dart';
import '../../auth/session_provider.dart';
import 'billing_settings_validation.dart';
import 'settings_repository.dart';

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
  @override
  Widget build(BuildContext context) {
    final canEdit = ref.watch(sessionProvider).valueOrNull?.role.canEditBillingSettings ?? false;
    // DS4 (ADM-10/11): the late fee rule and billing settings, then the waiver log.
    return Scaffold(
      body: RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(billingSettingsProvider);
          ref.invalidate(lateFeeWaiversProvider);
        },
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: staggered([
            const PageHeader(
              eyebrow: 'Settings · Admin',
              title: 'Late fees',
              subtitle: 'Rules for late fees, monthly maintenance, and every waiver.',
            ),
            const AdStrip(placement: AdPlacement.top, screen: 'SETTINGS'),
            const SizedBox(height: 12),
            AsyncBodyInline<BillingSettings>(
              value: ref.watch(billingSettingsProvider),
              onRetry: () => ref.invalidate(billingSettingsProvider),
              data: (s) => canEdit ? _SettingsForm(initial: s) : _SettingsView(settings: s),
            ),
            const SizedBox(height: 16),
            const SectionHeader('Waiver log'),
            const WaiverLog(),
            const SizedBox(height: 12),
            const AdStrip(placement: AdPlacement.bottom, screen: 'SETTINGS'),
          ]),
        ),
      ),
    );
  }
}

/// DS4 (ADM-10): every late fee waived, newest first, with the reason given.
class WaiverLog extends ConsumerWidget {
  const WaiverLog({super.key});

  static const _cols = [104.0, 84.0, 84.0, 200.0];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final fmt = DateFormat('d MMM y');
    const head = TextStyle(fontFamily: AppFonts.mono, fontSize: 10.5, letterSpacing: 0.6, color: AppColors.textMuted);
    Widget row(List<Widget> cells) => Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
          decoration: const BoxDecoration(border: Border(bottom: BorderSide(color: Color(0xFFEDF1EE)))),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            for (var i = 0; i < cells.length; i++)
              SizedBox(width: _cols[i], child: Align(alignment: Alignment.centerLeft, child: cells[i])),
          ]),
        );
    return AsyncBodyInline<List<LateFeeWaiver>>(
      value: ref.watch(lateFeeWaiversProvider),
      onRetry: () => ref.invalidate(lateFeeWaiversProvider),
      data: (list) => list.isEmpty
          ? const AppCard(child: Text('No late fees have been waived.', style: TextStyle(color: AppColors.textMuted)))
          : AppCard(
              padding: EdgeInsets.zero,
              child: SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  row(const [Text('APT CODE', style: head), Text('DATE', style: head), Text('WAIVED', style: head), Text('REASON', style: head)]),
                  for (final w in list)
                    row([
                      AptCodeTag(w.aptCode ?? 'Flat'),
                      Text(fmt.format(w.createdAt), style: const TextStyle(fontSize: 12.5)),
                      AmountText(w.amountPaise, fontSize: 13, fontWeight: FontWeight.w600, animate: false),
                      Text(w.reason, style: const TextStyle(fontSize: 12.5), maxLines: 3, overflow: TextOverflow.ellipsis),
                    ]),
                ]),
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
    Widget line(String label, String value) => Container(
          padding: const EdgeInsets.symmetric(vertical: 10),
          decoration: const BoxDecoration(border: Border(top: BorderSide(color: Color(0xFFEDF1EE)))),
          child: Row(children: [
            Expanded(child: Text(label, style: const TextStyle(fontSize: 13.5, color: AppColors.textMuted))),
            Text(value, style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600)),
          ]),
        );
    // DS4 (ADM-11): the read-only settings as one card.
    return AppCard(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        if (!s.saved)
          const Padding(padding: EdgeInsets.only(bottom: 10), child: InfoNote(tone: PillTone.amber, child: Text(_notSavedHint))),
        const EyebrowLabel('Billing and late fees'),
        const SizedBox(height: 8),
        line('Monthly maintenance', formatPaise(s.maintenancePaise)),
        line('Due day', 'Day ${s.dueDay} of each month'),
        line('Late fee', lateFeeLabel(s)),
        line('Late fee effective from', from == null ? 'Not set' : DateFormat('d MMM y').format(from)),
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
    return AppCard(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        if (!_saved)
          const Padding(padding: EdgeInsets.only(bottom: 12), child: InfoNote(tone: PillTone.amber, child: Text(_notSavedHint))),
        const EyebrowLabel('Late fee rule'),
        const SizedBox(height: 10),
        const FieldLabel('Type'),
        SegmentedTabs<String>(
          segments: const [('FLAT', 'Flat amount (₹)'), ('PERCENTAGE', 'Percentage (%)')],
          selected: _type,
          onChanged: (v) {
            if (!_busy) setState(() => _type = v);
          },
        ),
        const SizedBox(height: 12),
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              FieldLabel(percentage ? 'Late fee (% of the bill)' : 'Late fee (₹)'),
              TextField(
                controller: _lateFee,
                enabled: !_busy,
                keyboardType: const TextInputType.numberWithOptions(decimal: true),
                decoration: const InputDecoration(hintText: 'None'),
              ),
            ]),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const FieldLabel('Effective from'),
              InkWell(
                onTap: _busy ? null : _pickDate,
                child: InputDecorator(
                  decoration: InputDecoration(
                    suffixIcon: _from == null
                        ? const Icon(LucideIcons.calendarDays, size: 18)
                        : IconButton(
                            tooltip: 'Clear date',
                            icon: const Icon(LucideIcons.x, size: 16),
                            onPressed: _busy ? null : () => setState(() => _from = null),
                          ),
                  ),
                  child: Text(_from == null ? 'Not set' : DateFormat('d MMM y').format(_from!)),
                ),
              ),
            ]),
          ),
        ]),
        const SizedBox(height: 6),
        const Text('Leave the fee empty for no late fee. Future-dated changes apply only to bills generated after the date.',
            style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
        const SizedBox(height: 16),
        const EyebrowLabel('Monthly maintenance'),
        const SizedBox(height: 10),
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const FieldLabel('Amount (₹)'),
              TextField(
                controller: _maintenance,
                enabled: !_busy,
                keyboardType: const TextInputType.numberWithOptions(decimal: true),
              ),
            ]),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const FieldLabel('Due day', hint: '(1 to 28)'),
              TextField(controller: _dueDay, enabled: !_busy, keyboardType: TextInputType.number),
            ]),
          ),
        ]),
        const SizedBox(height: 16),
        if (_error != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ),
        PressScale(
          child: FilledButton(
            style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(50)),
            onPressed: _busy ? null : _save,
            child: _busy
                ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('Save settings'),
          ),
        ),
      ]),
    );
  }
}
