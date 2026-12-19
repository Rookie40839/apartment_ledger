import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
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

  /// DS4 (ADM-03): month, then an optional note, then review and generate.
  @override
  Widget build(BuildContext context) {
    final monthText = DateFormat('MMMM y').format(_month);
    final note = _description.text.trim();
    // The server refuses bills nobody can pay. While this is unknown it decides.
    final blocked = ref.watch(societyCanBePaidProvider).valueOrNull == false;
    final canFix = ref.watch(sessionProvider).valueOrNull?.role.canEditPaymentDetails ?? false;
    final stepper = Stepper(
      currentStep: _step,
      onStepTapped: _busy ? null : (i) => setState(() => _step = i),
      controlsBuilder: (context, details) {
        final last = details.stepIndex == 2;
        return Padding(
          padding: const EdgeInsets.only(top: 12),
          child: Row(children: [
            if (!last)
              FilledButton(onPressed: details.onStepContinue, child: const Text('Next'))
            else
              FilledButton(
                onPressed: _busy || blocked ? null : _generate,
                child: _busy
                    ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('Generate'),
              ),
            if (details.stepIndex > 0) ...[
              const SizedBox(width: 8),
              TextButton(onPressed: _busy ? null : details.onStepCancel, child: const Text('Back')),
            ],
          ]),
        );
      },
      onStepContinue: () => setState(() => _step = (_step + 1).clamp(0, 2)),
      onStepCancel: () => setState(() => _step = (_step - 1).clamp(0, 2)),
      steps: [
        Step(
          title: const Text('Month'),
          subtitle: Text(monthText),
          isActive: _step >= 0,
          state: _step > 0 ? StepState.complete : StepState.indexed,
          content: InputDecorator(
            decoration: const InputDecoration(labelText: 'Billing month'),
            child: DropdownButtonHideUnderline(
              child: DropdownButton<DateTime>(
                isExpanded: true,
                value: _month,
                items: [for (final m in _months) DropdownMenuItem(value: m, child: Text(DateFormat('MMMM y').format(m)))],
                onChanged: _busy ? null : (v) => setState(() => _month = v ?? _month),
              ),
            ),
          ),
        ),
        Step(
          title: const Text('Details'),
          subtitle: Text(note.isEmpty ? 'No note' : note, maxLines: 1, overflow: TextOverflow.ellipsis),
          isActive: _step >= 1,
          state: _step > 1 ? StepState.complete : StepState.indexed,
          content: TextField(
            controller: _description,
            onChanged: (_) => setState(() {}),
            decoration: const InputDecoration(labelText: 'Note on the bill (optional)'),
          ),
        ),
        Step(
          title: const Text('Review and generate'),
          isActive: _step >= 2,
          content: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('Creates one bill per flat for $monthText, using your maintenance settings. '
                'Flats that already have a bill for that month are skipped.'),
            if (note.isNotEmpty) ...[const SizedBox(height: 8), Text('Note: $note')],
            const SizedBox(height: 12),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
              ),
            if (_result != null) Padding(padding: const EdgeInsets.only(bottom: 8), child: Text(_result!)),
          ]),
        ),
      ],
    );
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Generate bills')),
      body: !blocked
          ? stepper
          : Column(children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
                child: NavCard(
                  icon: Icons.warning_amber_outlined,
                  title: 'Add payment details first',
                  subtitle: canFix
                      ? 'Residents could not pay these bills: no UPI ID or bank account is saved. Add one'
                      : 'Residents could not pay these bills: no UPI ID or bank account is saved. Ask a society admin to add one',
                  onTap: canFix ? () => context.go('/admin/more/payment-details') : null,
                ),
              ),
              Expanded(child: stepper),
            ]),
    );
  }
}
