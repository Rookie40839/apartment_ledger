import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../core/providers.dart';

/// FT2's one-off charge to one flat (a repair, a fine, a share of a common cost): POST /bills/special.
abstract class SpecialChargeRepository {
  Future<void> create({required String flatId, required String title, required int amountPaise, required DateTime dueDate});
}

String _isoDate(DateTime d) =>
    '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

class DioSpecialChargeRepository implements SpecialChargeRepository {
  DioSpecialChargeRepository(this._dio);
  final Dio _dio;

  @override
  Future<void> create({required String flatId, required String title, required int amountPaise, required DateTime dueDate}) async {
    try {
      await _dio.post<void>('/admin/accounting/bills/special', data: {
        'flatId': flatId,
        'title': title.trim(),
        'amountPaise': amountPaise,
        'dueDate': _isoDate(dueDate),
      });
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    }
  }
}

final specialChargeRepositoryProvider =
    Provider<SpecialChargeRepository>((ref) => DioSpecialChargeRepository(ref.watch(apiClientProvider).dio));

/// Checks the form before it is sent. Returns the error to show, or null.
String? specialChargeError({required String title, required int? paise, required DateTime? dueDate}) {
  if (title.trim().isEmpty) return 'Enter what the charge is for.';
  if (title.trim().length > 200) return 'Keep the title under 200 characters.';
  if (paise == null || paise <= 0) return 'Enter an amount in rupees, for example 1500 or 1500.50.';
  if (dueDate == null) return 'Choose the due date.';
  return null;
}

/// The form, as a dialog. Pops true when the charge was created.
class SpecialChargeDialog extends ConsumerStatefulWidget {
  const SpecialChargeDialog({super.key, required this.flatId, required this.flatLabel});
  final String flatId;
  final String flatLabel;

  @override
  ConsumerState<SpecialChargeDialog> createState() => _SpecialChargeDialogState();
}

class _SpecialChargeDialogState extends ConsumerState<SpecialChargeDialog> {
  final _title = TextEditingController();
  final _amount = TextEditingController();
  DateTime? _due;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _title.dispose();
    _amount.dispose();
    super.dispose();
  }

  Future<void> _pickDue() async {
    final now = DateTime.now();
    final d = await showDatePicker(
      context: context,
      initialDate: _due ?? now.add(const Duration(days: 15)),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 2, 12, 31),
      helpText: 'Due date',
    );
    if (d != null) setState(() => _due = d);
  }

  Future<void> _save() async {
    final paise = parseRupeesToPaise(_amount.text);
    final error = specialChargeError(title: _title.text, paise: paise, dueDate: _due);
    if (error != null) {
      setState(() => _error = error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(specialChargeRepositoryProvider)
          .create(flatId: widget.flatId, title: _title.text, amountPaise: paise!, dueDate: _due!);
      if (mounted) Navigator.pop(context, true);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text('Special charge for ${widget.flatLabel}'),
        content: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            TextField(controller: _title, maxLength: 200, decoration: const InputDecoration(labelText: 'What it is for')),
            TextField(
              controller: _amount,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: const InputDecoration(labelText: 'Amount (₹)'),
            ),
            const SizedBox(height: 8),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.event),
              title: Text(_due == null ? 'Choose the due date' : 'Due ${_isoDate(_due!)}'),
              onTap: _busy ? null : _pickDue,
            ),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
              ),
          ]),
        ),
        actions: [
          TextButton(onPressed: _busy ? null : () => Navigator.pop(context, false), child: const Text('Cancel')),
          FilledButton(onPressed: _busy ? null : _save, child: const Text('Add charge')),
        ],
      );
}
