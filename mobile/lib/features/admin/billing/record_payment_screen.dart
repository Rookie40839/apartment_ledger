import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../resident/dues/dues_repository.dart';
import '../../resident/dues/dues_screen.dart' show monthLabel;
import 'billing_repository.dart';
import 'payment_review.dart';
import 'payment_validation.dart';
import '../../../shared/amount_text.dart';
import '../../../shared/eyebrow_label.dart';
import '../../../core/theme.dart';
import '../../../shared/ad_strip.dart';
import '../../../shared/motion.dart';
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
            referenceId: _method == 'CASH' || _reference.text.trim().isEmpty ? null : _reference.text.trim(),
            notes: _notes.text.trim().isEmpty ? null : _notes.text.trim(),
            shown: preview,
          );
      ref.invalidate(adminBillsProvider);
      ref.invalidate(billSummaryProvider);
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
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
        children: staggered([
          const PageHeader(
            eyebrow: 'Billing · Admin',
            title: 'Record payment',
            subtitle: 'Cash, cheque, UPI, NEFT or bank transfer.',
          ),
          const AdStrip(placement: AdPlacement.top, screen: 'BILLING'),
          const SizedBox(height: 12),
          AppCard(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const FieldLabel('Apartment code'),
              InputDecorator(
                decoration: const InputDecoration(),
                child: Text(b.aptCode ?? 'Flat',
                    style: const TextStyle(fontFamily: AppFonts.mono, fontSize: 15, letterSpacing: 1)),
              ),
              const SizedBox(height: 6),
              Text('Bill for ${monthLabel(b.billingMonth)}',
                  style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
              const SizedBox(height: 14),
              Row(children: [
                const Expanded(child: EyebrowLabel('Outstanding')),
                AmountText(b.outstandingPaise, fontSize: 22, fontWeight: FontWeight.w700, alwaysShowPaise: true),
              ]),
            ]),
          ),
          const SizedBox(height: 12),
          AppCard(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const FieldLabel('Amount received (₹)'),
              TextField(
                controller: _amount,
                keyboardType: const TextInputType.numberWithOptions(decimal: true),
                decoration: const InputDecoration(hintText: '0.00'),
              ),
              const SizedBox(height: 12),
              const FieldLabel('Method'),
              DropdownButtonFormField<String>(
                initialValue: _method,
                isExpanded: true,
                items: [for (final (v, l) in _methods) DropdownMenuItem(value: v, child: Text(l))],
                onChanged: _busy ? null : (v) => setState(() => _method = v ?? _method),
              ),
              const SizedBox(height: 12),
              const FieldLabel('Payment date'),
              InkWell(
                onTap: _busy ? null : _pickDate,
                child: InputDecorator(
                  decoration: const InputDecoration(suffixIcon: Icon(LucideIcons.calendarDays, size: 18)),
                  child: Text(DateFormat('d MMM y').format(_date)),
                ),
              ),
              const SizedBox(height: 12),
              // Cash has no cheque number, UTR or transaction ID; the server refuses one.
              if (_method != 'CASH') ...[
                const FieldLabel('Reference / cheque no.', hint: '(optional)'),
                TextField(key: const Key('reference'), controller: _reference),
                const SizedBox(height: 12),
              ],
              const FieldLabel('Notes', hint: '(optional)'),
              TextField(controller: _notes),
            ]),
          ),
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
                  : const Text('Record payment'),
            ),
          ),
          const SizedBox(height: 14),
          const AdStrip(placement: AdPlacement.bottom, screen: 'BILLING'),
        ]),
      ),
    );
  }
}
