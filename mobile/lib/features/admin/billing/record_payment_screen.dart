import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../resident/dues/dues_repository.dart';
import '../../resident/dues/dues_screen.dart' show monthLabel;
import 'billing_repository.dart';
import 'payment_review.dart';
import 'payment_validation.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../shared/page_header.dart';
import '../../../shared/chrome.dart';

const _methods = [
  ('CASH', 'Cash'),
  ('CHEQUE', 'Cheque'),
  ('UPI', 'UPI'),
  ('NEFT', 'NEFT'),
  ('BANK_TRANSFER', 'Bank transfer'),
];

/// Records a payment received outside the app (cash, cheque, bank transfer).
class RecordPaymentScreen extends ConsumerStatefulWidget {
  const RecordPaymentScreen({super.key, required this.bill});
  final Bill bill;
  @override
  ConsumerState<RecordPaymentScreen> createState() => _RecordPaymentScreenState();
}

class _RecordPaymentScreenState extends ConsumerState<RecordPaymentScreen> {
  late final _amount = TextEditingController(text: _plain(widget.bill.outstandingPaise));
  final _reference = TextEditingController();
  final _notes = TextEditingController();
  String _method = 'CASH';
  DateTime _date = DateTime.now();
  bool _busy = false;
  String? _error;

  /// Paise as plain rupees for the text field, e.g. 150050 -> "1500.50".
  static String _plain(int paise) => '${paise ~/ 100}.${(paise % 100).toString().padLeft(2, '0')}';

  @override
  void dispose() {
    _amount.dispose();
    _reference.dispose();
    _notes.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final picked = await showDatePicker(
        context: context, initialDate: _date, firstDate: DateTime(2020), lastDate: DateTime.now());
    if (picked != null) setState(() => _date = picked);
  }

  Future<void> _save() async {
    if (_busy) return;
    final check = validateOfflinePayment(
      amountText: _amount.text,
      outstandingPaise: widget.bill.outstandingPaise,
      date: _date,
      now: DateTime.now(),
    );
    if (check.error != null) {
      setState(() => _error = check.error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    final repo = ref.read(billingRepositoryProvider);
    final paymentDate = DateFormat('yyyy-MM-dd').format(_date);
    try {
      // L1: a payment dated before a late fee was charged removes it; say so before recording.
      final preview = await repo.offlinePreview(billId: widget.bill.id, amountPaise: check.amountPaise!, paymentDate: paymentDate);
      if (preview.needsReview && mounted) {
        final ok = await showDialog<bool>(
          context: context,
          builder: (ctx) => AlertDialog(
            title: const Text('Record this payment?'),
            content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start,
                children: paymentReviewLines(ctx, preview, 'Recording')),
            actions: [
              TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
              FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Record payment')),
            ],
          ),
        );
        if (ok != true) return;
      }
      await repo.recordOffline(
            billId: widget.bill.id,
            amountPaise: check.amountPaise!,
            method: _method,
            paymentDate: paymentDate,
            referenceId: _reference.text.trim().isEmpty ? null : _reference.text.trim(),
            notes: _notes.text.trim().isEmpty ? null : _notes.text.trim(),
            shown: preview,
          );
      ref.invalidate(adminBillsProvider);
      ref.invalidate(adminPaymentsProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Payment recorded.')));
      Navigator.of(context).pop();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final b = widget.bill;
    return Scaffold(
      appBar: SubPageAppBar(),
      // DS4 (ADM-05): the bill in a summary card, then the same form and checks.
      body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 24), children: [
        PageHeader(title: 'Record payment', subtitle: '${b.aptCode ?? 'Flat'} · ${monthLabel(b.billingMonth)}'),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              const EyebrowLabel('Outstanding'),
              const SizedBox(height: 6),
              AmountText(b.outstandingPaise, fontSize: 26, fontWeight: FontWeight.w700, alwaysShowPaise: true),
            ]),
          ),
        ),
        const SizedBox(height: 16),
        TextField(
          controller: _amount,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: const InputDecoration(labelText: 'Amount received (₹)'),
        ),
        const SizedBox(height: 12),
        InputDecorator(
          decoration: const InputDecoration(labelText: 'Method'),
          child: DropdownButtonHideUnderline(
            child: DropdownButton<String>(
              isExpanded: true,
              value: _method,
              items: [for (final (v, l) in _methods) DropdownMenuItem(value: v, child: Text(l))],
              onChanged: _busy ? null : (v) => setState(() => _method = v ?? _method),
            ),
          ),
        ),
        const SizedBox(height: 12),
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('Payment date'),
          subtitle: Text(DateFormat('d MMM y').format(_date)),
          trailing: const Icon(Icons.calendar_today_outlined),
          onTap: _busy ? null : _pickDate,
        ),
        TextField(controller: _reference, decoration: const InputDecoration(labelText: 'Reference / cheque no. (optional)')),
        const SizedBox(height: 12),
        TextField(controller: _notes, decoration: const InputDecoration(labelText: 'Notes (optional)')),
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
              : const Text('Record payment'),
        ),
      ]),
    );
  }
}
