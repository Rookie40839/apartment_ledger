import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../shared/async_body.dart';
import '../../auth/session_provider.dart';
import '../people/people_repository.dart';
import 'accounting_repository.dart';
import 'expense_forms.dart' show checkAmount;

const maxJournalDescription = 500;

/// Past manual journals. Everyone in the admin area can read them; AUDITOR cannot add one.
class JournalListScreen extends ConsumerWidget {
  const JournalListScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canWrite = ref.watch(sessionProvider).valueOrNull?.role.canWrite ?? false;
    return Scaffold(
      appBar: AppBar(title: const Text('Journal entries')),
      floatingActionButton: canWrite
          ? FloatingActionButton.extended(
              onPressed: () => Navigator.of(context)
                  .push(MaterialPageRoute<void>(builder: (_) => const JournalFormScreen())),
              icon: const Icon(Icons.add),
              label: const Text('New entry'),
            )
          : null,
      body: AsyncBody<List<Journal>>(
        value: ref.watch(journalsProvider),
        onRetry: () => ref.invalidate(journalsProvider),
        data: (journals) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(journalsProvider);
            await ref.read(journalsProvider.future);
          },
          child: journals.isEmpty
              ? ListView(children: const [
                  Padding(padding: EdgeInsets.all(24), child: Center(child: Text('No journal entries yet.'))),
                ])
              : ListView.separated(
                  itemCount: journals.length,
                  separatorBuilder: (_, __) => const Divider(height: 1),
                  itemBuilder: (_, i) {
                    final j = journals[i];
                    return ListTile(
                      title: Text(j.description),
                      subtitle: Text('${j.entryDate}\nDr ${journalAccountLabel(j.debitAccount)}\nCr ${journalAccountLabel(j.creditAccount)}'),
                      isThreeLine: true,
                      trailing: Text(formatPaise(j.amountPaise)),
                    );
                  },
                ),
        ),
      ),
    );
  }
}

class JournalFormScreen extends ConsumerStatefulWidget {
  const JournalFormScreen({super.key});
  @override
  ConsumerState<JournalFormScreen> createState() => _JournalFormScreenState();
}

class _JournalFormScreenState extends ConsumerState<JournalFormScreen> {
  final _amount = TextEditingController();
  final _description = TextEditingController();
  String? _debit;
  String? _credit;
  String? _flatId;
  bool _busy = false;
  String? _error;

  bool get _needsFlat => perFlatAccounts.contains(_debit) || perFlatAccounts.contains(_credit);

  @override
  void dispose() {
    _amount.dispose();
    _description.dispose();
    super.dispose();
  }

  /// Checks the form the way the server does; returns the error to show, or null.
  String? _validate(({int? paise, String? error}) amount, String description) {
    if (_debit == null || _credit == null) return 'Choose both a debit and a credit account.';
    if (_debit == _credit) return 'Debit and credit accounts must be different.';
    if (amount.error != null) return amount.error;
    if (_needsFlat && _flatId == null) return 'Choose the flat this entry is for.';
    if (description.isEmpty) return 'Enter a description.';
    if (description.length > maxJournalDescription) return 'The description must be at most $maxJournalDescription characters.';
    return null;
  }

  Future<bool> _confirm(int paise, String? flatLabel) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Post this journal?'),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Debit  ${journalAccountLabel(_debit!)}  ${formatPaise(paise)}'),
          const SizedBox(height: 4),
          Text('Credit  ${journalAccountLabel(_credit!)}  ${formatPaise(paise)}'),
          if (flatLabel != null) ...[const SizedBox(height: 8), Text('Flat  $flatLabel')],
          const SizedBox(height: 8),
          const Text('Journal entries cannot be edited or deleted.'),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Post')),
        ],
      ),
    );
    return ok == true;
  }

  Future<void> _save(List<Flat> flats) async {
    if (_busy) return;
    final amount = checkAmount(_amount.text);
    final description = _description.text.trim();
    final error = _validate(amount, description);
    if (error != null) {
      setState(() => _error = error);
      return;
    }
    final flatId = _needsFlat ? _flatId : null;
    final flatLabel = flatId == null ? null : flats.firstWhere((f) => f.id == flatId).label;
    if (!await _confirm(amount.paise!, flatLabel)) return;

    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(accountingRepositoryProvider).addJournal(
            debitAccount: _debit!,
            creditAccount: _credit!,
            amountPaise: amount.paise!,
            description: description,
            flatId: flatId,
          );
      ref.invalidate(journalsProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Journal posted.')));
      Navigator.of(context).pop();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Widget _accountField(String label, String? value, ValueChanged<String?> onChanged) => InputDecorator(
        decoration: InputDecoration(labelText: label),
        child: DropdownButtonHideUnderline(
          child: DropdownButton<String>(
            key: ValueKey(label),
            isExpanded: true,
            value: value,
            hint: const Text('Choose'),
            items: [
              for (final e in journalAccounts.entries) DropdownMenuItem(value: e.key, child: Text(e.value)),
            ],
            onChanged: _busy ? null : onChanged,
          ),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final flats = _needsFlat ? ref.watch(flatsProvider) : null;
    return Scaffold(
      appBar: AppBar(title: const Text('New journal entry')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        _accountField('Debit account', _debit, (v) => setState(() => _debit = v)),
        const SizedBox(height: 12),
        _accountField('Credit account', _credit, (v) => setState(() => _credit = v)),
        const SizedBox(height: 12),
        TextField(
          controller: _amount,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: const InputDecoration(labelText: 'Amount (₹)'),
        ),
        if (flats != null) ...[
          const SizedBox(height: 12),
          AsyncBodyInline<List<Flat>>(
            value: flats,
            onRetry: () => ref.invalidate(flatsProvider),
            data: (list) => InputDecorator(
              decoration: const InputDecoration(labelText: 'Flat'),
              child: DropdownButtonHideUnderline(
                child: DropdownButton<String>(
                  key: const ValueKey('Flat'),
                  isExpanded: true,
                  value: _flatId,
                  hint: const Text('Choose'),
                  items: [for (final f in list) DropdownMenuItem(value: f.id, child: Text(f.label))],
                  onChanged: _busy ? null : (v) => setState(() => _flatId = v),
                ),
              ),
            ),
          ),
        ],
        const SizedBox(height: 12),
        TextField(
          controller: _description,
          maxLength: maxJournalDescription,
          maxLines: 3,
          minLines: 1,
          decoration: const InputDecoration(labelText: 'Description'),
        ),
        const SizedBox(height: 16),
        if (_error != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ),
        FilledButton(
          onPressed: _busy ? null : () => _save(flats?.valueOrNull ?? const []),
          child: _busy
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Text('Review and post'),
        ),
      ]),
    );
  }
}
