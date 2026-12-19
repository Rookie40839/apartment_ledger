import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import 'accounting_repository.dart';
import '../../../shared/chrome.dart';

/// Checks a refund before it is sent. Returns the error to show, or null.
String? refundError({required int? paise, required int balancePaise, required String note}) {
  if (paise == null || paise <= 0) return 'Enter an amount in rupees greater than zero, with at most 2 decimals.';
  if (paise > balancePaise) return 'The refund cannot be more than the credit (${formatPaise(balancePaise)}).';
  if (note.trim().isEmpty) return 'Say how it was paid back (cash, cheque number, UPI reference).';
  return null;
}

/// Flats the society holds credit for, with "Record refund". Only roles the server allows reach this screen.
class AdvancesScreen extends ConsumerWidget {
  const AdvancesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Resident advances')),
      body: AsyncBody<List<AdvanceBalance>>(
        value: ref.watch(advancesProvider),
        onRetry: () => ref.invalidate(advancesProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(advancesProvider);
            await ref.read(advancesProvider.future);
          },
          child: list.isEmpty
              ? ListView(children: const [
                  Padding(padding: EdgeInsets.all(24), child: Center(child: Text('No flat has credit right now.'))),
                ])
              : ListView(padding: const EdgeInsets.all(16), children: [
                  Text('Total held ${formatPaise(list.fold(0, (sum, a) => sum + a.balancePaise))}',
                      style: Theme.of(context).textTheme.titleMedium),
                  const SizedBox(height: 8),
                  for (final a in list)
                    Card(
                      child: ListTile(
                        title: Text(a.aptCode ?? 'Flat'),
                        subtitle: Text('Credit ${formatPaise(a.balancePaise)}'),
                        trailing: TextButton(
                          onPressed: () => showDialog<void>(context: context, builder: (_) => RefundDialog(advance: a)),
                          child: const Text('Record refund'),
                        ),
                      ),
                    ),
                ]),
        ),
      ),
    );
  }
}

/// Records a refund the committee has already paid. It does not move money.
class RefundDialog extends ConsumerStatefulWidget {
  const RefundDialog({super.key, required this.advance});
  final AdvanceBalance advance;
  @override
  ConsumerState<RefundDialog> createState() => _RefundDialogState();
}

class _RefundDialogState extends ConsumerState<RefundDialog> {
  final _amount = TextEditingController();
  final _note = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    final b = widget.advance.balancePaise;
    _amount.text = '${b ~/ 100}.${(b % 100).toString().padLeft(2, '0')}';
  }

  @override
  void dispose() {
    _amount.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_busy) return;
    final paise = parseRupeesToPaise(_amount.text);
    final error = refundError(paise: paise, balancePaise: widget.advance.balancePaise, note: _note.text);
    if (error != null) {
      setState(() => _error = error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(accountingRepositoryProvider)
          .recordRefund(flatId: widget.advance.flatId, amountPaise: paise!, note: _note.text.trim());
      ref.invalidate(advancesProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Refund recorded.')));
      Navigator.of(context).pop();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text('Refund to ${widget.advance.aptCode ?? 'flat'}'),
      content: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text('Record money the committee has already paid back. This does not send any money.'),
          const SizedBox(height: 12),
          TextField(
            controller: _amount,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: const InputDecoration(labelText: 'Amount (₹)'),
          ),
          const SizedBox(height: 8),
          TextField(controller: _note, decoration: const InputDecoration(labelText: 'How it was paid (required)')),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
        ]),
      ),
      actions: [
        TextButton(onPressed: _busy ? null : () => Navigator.of(context).pop(), child: const Text('Cancel')),
        FilledButton(onPressed: _busy ? null : _save, child: const Text('Record refund')),
      ],
    );
  }
}
