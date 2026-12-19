import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../../auth/session_provider.dart';
import '../settings/settings_repository.dart';
import 'billing_repository.dart';
import '../../../shared/chrome.dart';

/// The months the server takes: two back to the next one, as first-of-month dates.
List<DateTime> billableMonths(DateTime now) =>
    [for (var i = -2; i <= 1; i++) DateTime(now.year, now.month + i, 1)].reversed.toList();

class GenerateBillsScreen extends ConsumerStatefulWidget {
  const GenerateBillsScreen({super.key});
  @override
  ConsumerState<GenerateBillsScreen> createState() => _GenerateBillsScreenState();
}

class _GenerateBillsScreenState extends ConsumerState<GenerateBillsScreen> {
  late final List<DateTime> _months = billableMonths(DateTime.now());
  late DateTime _month = DateTime(DateTime.now().year, DateTime.now().month, 1);
  final _description = TextEditingController();
  bool _busy = false;
  String? _error;
  String? _result;

  @override
  void dispose() {
    _description.dispose();
    super.dispose();
  }

  Future<void> _generate({bool confirmPastDue = false}) async {
    if (_busy) return;
    String? pastDue;
    setState(() {
      _busy = true;
      _error = null;
      _result = null;
    });
    try {
      final r = await ref.read(billingRepositoryProvider).generate(
            billingMonth: DateFormat('yyyy-MM-dd').format(_month),
            description: _description.text.trim().isEmpty ? null : _description.text.trim(),
            confirmPastDue: confirmPastDue,
          );
      ref.invalidate(adminBillsProvider);
      if (mounted) {
        setState(() => _result = r.created == 0 && r.skippedExisting > 0
            ? 'Bills for this month already exist (${r.skippedExisting} flats). Nothing new was created.'
            : 'Created ${r.created} bills. Skipped ${r.skippedExisting} that already existed.');
      }
    } on ApiError catch (e) {
      if (e.code == ApiError.paymentDetailsMissing) ref.invalidate(societyCanBePaidProvider);
      if (e.code == ApiError.billsPastDue) {
        pastDue = e.message;
      } else if (mounted) {
        setState(() => _error = e.message);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
    if (pastDue == null || !mounted) return;
    final anyway = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('These bills are already due'),
        content: Text(pastDue!),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Make them anyway')),
        ],
      ),
    );
    if (anyway == true && mounted) await _generate(confirmPastDue: true);
  }

  int _step = 0;

  static const _stepTitles = ['Select month', 'Add a note', 'Review and generate'];

  /// DS4 (ADM-03): month, then an optional note, then review and generate.
  @override
  Widget build(BuildContext context) {
    final monthText = DateFormat('MMMM y').format(_month);
    final note = _description.text.trim();
    // The server refuses bills nobody can pay. While this is unknown it decides.
    final blocked = ref.watch(societyCanBePaidProvider).valueOrNull == false;
    final canFix = ref.watch(sessionProvider).valueOrNull?.role.canEditPaymentDetails ?? false;
    final settings = ref.watch(billingSettingsProvider).valueOrNull;
    final monthKey = DateFormat('yyyy-MM-dd').format(_month);
    final existing = (ref.watch(adminBillsProvider).valueOrNull ?? const [])
        .where((b) => b.billingMonth == monthKey && b.status != 'VOID' && b.status != 'CANCELLED')
        .length;
    const muted = TextStyle(fontSize: 12, color: AppColors.textMuted);

    final Widget body = switch (_step) {
      0 => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const FieldLabel('Billing month'),
          DropdownButtonFormField<DateTime>(
            initialValue: _month,
            isExpanded: true,
            items: [for (final m in _months) DropdownMenuItem(value: m, child: Text(DateFormat('MMM y').format(m)))],
            onChanged: _busy ? null : (v) => setState(() => _month = v ?? _month),
          ),
          if (existing > 0) ...[
            const SizedBox(height: 6),
            Text(
              '${DateFormat('MMMM').format(_month)} bills already exist for $existing ${existing == 1 ? 'flat' : 'flats'}. '
              'Generating again is skipped for those.',
              style: const TextStyle(fontSize: 12, color: Color(0xFFB0700E)),
            ),
          ],
          if (settings != null) ...[
            const SizedBox(height: 14),
            const FieldLabel('Due date (day of month)'),
            InputDecorator(
              decoration: const InputDecoration(),
              child: Text('${settings.dueDay}', style: const TextStyle(fontSize: 15)),
            ),
            const SizedBox(height: 6),
            Text('From your billing settings. Change it in Society settings.', style: muted),
          ],
        ]),
      1 => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const FieldLabel('Note on the bill', hint: '(optional)'),
          TextField(
            controller: _description,
            onChanged: (_) => setState(() {}),
            decoration: const InputDecoration(hintText: 'e.g. Includes lift repair share'),
          ),
        ]),
      _ => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Creates one bill per flat for $monthText, using your maintenance settings. '
              'Flats that already have a bill for that month are skipped.'),
          if (note.isNotEmpty) ...[const SizedBox(height: 8), Text('Note: $note')],
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(top: 10),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          if (_result != null) Padding(padding: const EdgeInsets.only(top: 10), child: Text(_result!)),
        ]),
    };

    return Scaffold(
      appBar: SubPageAppBar(),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
        children: staggered([
          const PageHeader(
            eyebrow: 'Billing · Admin',
            title: 'Generate bills',
            subtitle: 'Bulk maintenance bills, addressed by apartment code.',
          ),
          const AdStrip(placement: AdPlacement.top, screen: 'BILLING'),
          const SizedBox(height: 14),
          if (blocked)
            NavCard(
              icon: Icons.warning_amber_outlined,
              title: 'Add payment details first',
              subtitle: canFix
                  ? 'Residents could not pay these bills: no UPI ID or bank account is saved. Add one'
                  : 'Residents could not pay these bills: no UPI ID or bank account is saved. Ask a society admin to add one',
              onTap: canFix ? () => context.go('/admin/more/payment-details') : null,
            ),
          Row(children: [
            for (var i = 0; i < 3; i++) ...[
              if (i > 0) const SizedBox(width: 6),
              Expanded(
                child: AnimatedContainer(
                  duration: const Duration(milliseconds: 300),
                  height: 4,
                  decoration: BoxDecoration(
                    color: i <= _step ? AppColors.action : const Color(0xFFDDE4DF),
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
              ),
            ],
          ]),
          const SizedBox(height: 10),
          Text('Step ${_step + 1} of 3', style: muted),
          const SizedBox(height: 16),
          AnimatedSwitcher(
            duration: const Duration(milliseconds: 200),
            child: Text(_stepTitles[_step],
                key: ValueKey(_step),
                style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
          ),
          const SizedBox(height: 12),
          AppCard(
            child: AnimatedSwitcher(
              duration: Motion.enabled(context) ? const Duration(milliseconds: 220) : Duration.zero,
              child: KeyedSubtree(key: ValueKey(_step), child: body),
            ),
          ),
          if (settings != null) ...[
            const SizedBox(height: 12),
            InfoNote(
              icon: LucideIcons.sun,
              tone: PillTone.blue,
              child: Text('Default maintenance is ${formatPaise(settings.maintenancePaise).replaceAll('.00', '')} per flat.'
                  '${settings.lateFeeValue == null || settings.lateFeeValue == 0 ? '' : settings.lateFeeType == 'PERCENTAGE' ? ' Late fee is ${(settings.lateFeeValue! / 100).toStringAsFixed(settings.lateFeeValue! % 100 == 0 ? 0 : 2)}% when overdue.' : ' Late fee is ${formatPaise(settings.lateFeeValue!).replaceAll('.00', '')} when overdue.'}'),
            ),
          ],
          const SizedBox(height: 16),
          Row(children: [
            if (_step > 0) ...[
              Expanded(
                child: OutlinedButton(
                  onPressed: _busy ? null : () => setState(() => _step--),
                  style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(50)),
                  child: const Text('Back'),
                ),
              ),
              const SizedBox(width: 10),
            ],
            Expanded(
              flex: 2,
              child: PressScale(
                child: FilledButton(
                  style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(50)),
                  onPressed: _step < 2 ? () => setState(() => _step++) : (_busy || blocked ? null : _generate),
                  child: _busy
                      ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                      : Text(_step < 2 ? 'Next' : 'Generate'),
                ),
              ),
            ),
          ]),
          const SizedBox(height: 14),
          const AdStrip(placement: AdPlacement.bottom, screen: 'BILLING'),
        ]),
      ),
    );
  }
}
