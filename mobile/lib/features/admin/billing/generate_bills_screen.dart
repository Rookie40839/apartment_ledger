import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import 'billing_repository.dart';

/// Months a committee would plausibly bill: the last 3 and the next one, as first-of-month dates.
List<DateTime> billableMonths(DateTime now) =>
    [for (var i = -3; i <= 1; i++) DateTime(now.year, now.month + i, 1)].reversed.toList();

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

  Future<void> _generate() async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
      _result = null;
    });
    try {
      final r = await ref.read(billingRepositoryProvider).generate(
            billingMonth: DateFormat('yyyy-MM-dd').format(_month),
            description: _description.text.trim().isEmpty ? null : _description.text.trim(),
          );
      ref.invalidate(adminBillsProvider);
      if (mounted) {
        setState(() => _result = r.created == 0 && r.skippedExisting > 0
            ? 'Bills for this month already exist (${r.skippedExisting} flats). Nothing new was created.'
            : 'Created ${r.created} bills. Skipped ${r.skippedExisting} that already existed.');
      }
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Generate bills')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        const Text('Creates one bill per flat for the month you choose, using your maintenance settings. '
            'Flats that already have a bill for that month are skipped.'),
        const SizedBox(height: 16),
        InputDecorator(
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
        const SizedBox(height: 12),
        TextField(
          controller: _description,
          decoration: const InputDecoration(labelText: 'Note on the bill (optional)'),
        ),
        const SizedBox(height: 16),
        if (_error != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ),
        if (_result != null) Padding(padding: const EdgeInsets.only(bottom: 12), child: Text(_result!)),
        FilledButton(
          onPressed: _busy ? null : _generate,
          child: _busy
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Text('Generate'),
        ),
      ]),
    );
  }
}
