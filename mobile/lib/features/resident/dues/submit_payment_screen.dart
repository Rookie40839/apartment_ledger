import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../shared/page_header.dart';
import '../dashboard_repository.dart';
import 'dues_repository.dart';
import 'dues_screen.dart' show monthLabel;
import 'utr_payment.dart';

/// M1: the UTR of a payment already made to the society. Pops with true once the server has it.
class SubmitPaymentScreen extends ConsumerStatefulWidget {
  const SubmitPaymentScreen({super.key, required this.bill, required this.payablePaise});
  final Bill bill;

  /// Outstanding minus what already waits for the committee.
  final int payablePaise;

  @override
  ConsumerState<SubmitPaymentScreen> createState() => _SubmitPaymentScreenState();
}

class _SubmitPaymentScreenState extends ConsumerState<SubmitPaymentScreen> {
  late final _amount = TextEditingController(
      text: '${widget.payablePaise ~/ 100}.${(widget.payablePaise % 100).toString().padLeft(2, '0')}');
  final _utr = TextEditingController();
  final _note = TextEditingController();
  String _method = 'UPI';
  DateTime _date = indiaToday();
  UtrFormCheck _check = const UtrFormCheck();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _amount.dispose();
    _utr.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final today = indiaToday();
    final earliest = earliestPaymentDate(widget.bill.billingMonth);
    final picked = await showDatePicker(
      context: context,
      initialDate: _date,
      firstDate: earliest.isBefore(today) ? earliest : today,
      lastDate: today,
    );
    if (picked != null) setState(() => _date = picked);
  }

  Future<void> _submit() async {
    if (_busy) return;
    final check = checkUtrForm(
      amountText: _amount.text,
      utr: _utr.text,
      date: _date,
      note: _note.text,
      payablePaise: widget.payablePaise,
      billingMonth: widget.bill.billingMonth,
    );
    setState(() {
      _check = check;
      _error = null;
      _busy = check.ok;
    });
    if (!check.ok) return;
    final note = _note.text.trim();
    try {
      await ref.read(duesRepositoryProvider).submitPayment(
            billId: widget.bill.id,
            amountPaise: check.amountPaise!,
            method: _method,
            utr: _utr.text.trim(),
            paymentDate: DateFormat('yyyy-MM-dd').format(_date),
            note: note.isEmpty ? null : note,
          );
      ref.invalidate(billsProvider);
      ref.invalidate(paymentsProvider);
      ref.invalidate(paymentDetailsProvider);
      ref.invalidate(residentDashboardProvider);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiError catch (e) {
      if (mounted) {
        setState(() {
          _error = e.message;
          _busy = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final error = Theme.of(context).colorScheme.error;
    return Scaffold(
      appBar: AppBar(),
      body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 24), children: [
        PageHeader(title: 'Submit payment', subtitle: 'Bill for ${monthLabel(widget.bill.billingMonth)}'),
        TextField(
          controller: _amount,
          enabled: !_busy,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(labelText: 'Amount paid (₹)', errorText: _check.amountError),
        ),
        const SizedBox(height: 12),
        InputDecorator(
          decoration: const InputDecoration(labelText: 'Paid by'),
          child: DropdownButtonHideUnderline(
            child: DropdownButton<String>(
              isExpanded: true,
              value: _method,
              items: [for (final (v, l) in paymentMethods) DropdownMenuItem(value: v, child: Text(l))],
              onChanged: _busy ? null : (v) => setState(() => _method = v ?? _method),
            ),
          ),
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _utr,
          enabled: !_busy,
          keyboardType: TextInputType.text,
          autocorrect: false,
          enableSuggestions: false,
          decoration: InputDecoration(
            labelText: 'UTR / reference number',
            helperText: '12-digit UTR from your UPI app or bank SMS',
            errorText: _check.utrError,
          ),
        ),
        const SizedBox(height: 8),
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('Payment date'),
          subtitle: Text(DateFormat('d MMM y').format(_date)),
          trailing: const Icon(Icons.calendar_today_outlined),
          onTap: _busy ? null : _pickDate,
        ),
        if (_check.dateError != null) Text(_check.dateError!, style: TextStyle(color: error, fontSize: 12)),
        const SizedBox(height: 4),
        TextField(
          controller: _note,
          enabled: !_busy,
          maxLines: 2,
          decoration: InputDecoration(labelText: 'Note (optional)', errorText: _check.noteError),
        ),
        const SizedBox(height: 16),
        if (_error != null)
          Padding(padding: const EdgeInsets.only(bottom: 12), child: Text(_error!, style: TextStyle(color: error))),
        FilledButton(
          onPressed: _busy ? null : _submit,
          child: _busy
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Text('Submit payment'),
        ),
      ]),
    );
  }
}
