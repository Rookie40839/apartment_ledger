import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../shared/page_header.dart';
import '../dashboard_repository.dart';
import 'dues_repository.dart';
import 'dues_screen.dart' show monthLabel;
import 'utr_payment.dart';
import '../../../shared/chrome.dart';

/// M1: the UTR of a payment already made to the society. Pops with true once the server has it.
class SubmitPaymentScreen extends ConsumerStatefulWidget {
  const SubmitPaymentScreen({super.key, required this.bills});

  /// The bills this one transfer pays. Not empty.
  final List<BillToPay> bills;

  @override
  ConsumerState<SubmitPaymentScreen> createState() => _SubmitPaymentScreenState();
}

class _SubmitPaymentScreenState extends ConsumerState<SubmitPaymentScreen> {
  late final _amounts = {
    for (final b in widget.bills)
      b.id: TextEditingController(
          text: '${b.payablePaise ~/ 100}.${(b.payablePaise % 100).toString().padLeft(2, '0')}'),
  };
  final _utr = TextEditingController();
  final _note = TextEditingController();
  final _extra = TextEditingController();
  String _method = 'UPI';
  DateTime _date = indiaToday();
  UtrFormCheck _check = const UtrFormCheck();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    for (final c in _amounts.values) {
      c.dispose();
    }
    _utr.dispose();
    _note.dispose();
    _extra.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final today = indiaToday();
    final earliest = earliestDateFor(widget.bills);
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
      bills: widget.bills,
      amountTexts: {for (final e in _amounts.entries) e.key: e.value.text},
      utr: _utr.text,
      date: _date,
      note: _note.text,
      extra: _extra.text,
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
            allocations: check.allocations,
            method: _method,
            utr: _utr.text.trim(),
            paymentDate: DateFormat('yyyy-MM-dd').format(_date),
            note: note.isEmpty ? null : note,
            extraPaise: check.extraPaise,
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
    final several = widget.bills.length > 1;
    return Scaffold(
      appBar: SubPageAppBar(),
      body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 24), children: [
        PageHeader(
          title: 'Submit payment',
          subtitle: several
              ? 'One transfer for ${widget.bills.length} bills'
              : 'Bill for ${monthLabel(widget.bills.first.billingMonth)}',
        ),
        for (final b in widget.bills) ...[
          TextField(
            controller: _amounts[b.id],
            enabled: !_busy,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: InputDecoration(
              labelText: several ? '${monthLabel(b.billingMonth)} (₹)' : 'Amount paid (₹)',
              errorText: _check.amountErrors[b.id],
            ),
          ),
          const SizedBox(height: 12),
        ],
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
          controller: _extra,
          enabled: !_busy,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(
            labelText: 'Extra (kept as credit)',
            hintText: '0',
            helperText: 'Only if you sent more than your bills. The committee confirms it.',
            helperMaxLines: 2,
            errorText: _check.extraError,
          ),
        ),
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
