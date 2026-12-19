import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../core/storage_upload.dart';
import '../../../shared/async_body.dart';
import 'accounting_repository.dart';
import '../../../shared/chrome.dart';

/// Monthly cron in the 6-field form the server's scheduler parses: second minute hour day month weekday.
/// Days 29-31 are not offered because shorter months would skip them.
String monthlyCron(int day) {
  if (day < 1 || day > 28) throw ArgumentError.value(day, 'day', 'must be 1-28');
  return '0 0 0 $day * *';
}

const maxInvoiceBytes = 5 * 1024 * 1024;

/// Content types the server accepts for invoices. Null means not supported.
String? invoiceContentType(String fileName) {
  final dot = fileName.lastIndexOf('.');
  if (dot < 0) return null;
  switch (fileName.substring(dot + 1).toLowerCase()) {
    case 'pdf':
      return 'application/pdf';
    case 'jpg':
    case 'jpeg':
      return 'image/jpeg';
    case 'png':
      return 'image/png';
    case 'webp':
      return 'image/webp';
  }
  return null;
}

/// Shared by both forms: validates amount text and returns paise or an error message.
({int? paise, String? error}) checkAmount(String text) {
  final paise = parseRupeesToPaise(text);
  if (paise == null) return (paise: null, error: 'Enter the amount in rupees, with at most 2 decimals.');
  if (paise <= 0) return (paise: null, error: 'The amount must be more than zero.');
  return (paise: paise, error: null);
}

class _CategoryField extends ConsumerWidget {
  const _CategoryField({required this.value, required this.onChanged});
  final String? value;
  final ValueChanged<String?> onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return AsyncBodyInline<List<ExpenseCategory>>(
      value: ref.watch(expenseCategoriesProvider),
      onRetry: () => ref.invalidate(expenseCategoriesProvider),
      data: (cats) => InputDecorator(
        decoration: const InputDecoration(labelText: 'Category'),
        child: DropdownButtonHideUnderline(
          child: DropdownButton<String>(
            isExpanded: true,
            value: value,
            hint: const Text('Choose'),
            items: [for (final c in cats) DropdownMenuItem(value: c.id, child: Text(c.name))],
            onChanged: onChanged,
          ),
        ),
      ),
    );
  }
}

class AddExpenseScreen extends ConsumerStatefulWidget {
  const AddExpenseScreen({super.key});
  @override
  ConsumerState<AddExpenseScreen> createState() => _AddExpenseScreenState();
}

class _AddExpenseScreenState extends ConsumerState<AddExpenseScreen> {
  final _amount = TextEditingController();
  final _vendor = TextEditingController();
  final _description = TextEditingController();
  String? _category;
  DateTime _date = DateTime.now();
  bool _busy = false;
  String? _error;
  PlatformFile? _invoice;
  Uint8List? _invoiceBytes;

  @override
  void dispose() {
    _amount.dispose();
    _vendor.dispose();
    _description.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final d = await showDatePicker(context: context, initialDate: _date, firstDate: DateTime(2020), lastDate: DateTime.now());
    if (d != null) setState(() => _date = d);
  }

  Future<void> _pickInvoice() async {
    final file = await FilePicker.pickFile(type: FileType.custom, allowedExtensions: const ['pdf', 'jpg', 'jpeg', 'png', 'webp']);
    if (file == null) return;
    if (invoiceContentType(file.name) == null) {
      setState(() => _error = 'Choose a PDF, JPG, PNG or WebP file.');
      return;
    }
    final bytes = await file.readAsBytes();
    if (bytes.isEmpty) {
      setState(() => _error = 'That file is empty.');
      return;
    }
    if (bytes.length > maxInvoiceBytes) {
      setState(() => _error = 'That file is larger than 5 MB.');
      return;
    }
    if (!mounted) return;
    setState(() {
      _invoice = file;
      _invoiceBytes = bytes;
      _error = null;
    });
  }

  Future<String?> _uploadInvoice() async {
    final file = _invoice;
    final bytes = _invoiceBytes;
    if (file == null || bytes == null) return null;
    final type = invoiceContentType(file.name)!;
    final repo = ref.read(accountingRepositoryProvider);
    final target = await repo.invoiceUploadTarget(file.name, type, bytes.length);
    await putToPresignedUrl(target.url, bytes, type);
    return target.s3Key;
  }

  Future<void> _save() async {
    if (_busy) return;
    final amount = checkAmount(_amount.text);
    if (_category == null) {
      setState(() => _error = 'Choose a category.');
      return;
    }
    if (amount.error != null) {
      setState(() => _error = amount.error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final invoiceKey = await _uploadInvoice();
      await ref.read(accountingRepositoryProvider).addExpense(
            invoiceS3Key: invoiceKey,
            categoryId: _category!,
            expenseDate: DateFormat('yyyy-MM-dd').format(_date),
            amountPaise: amount.paise!,
            vendor: _vendor.text.trim().isEmpty ? null : _vendor.text.trim(),
            description: _description.text.trim().isEmpty ? null : _description.text.trim(),
          );
      ref.invalidate(expensesProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Expense recorded.')));
      Navigator.of(context).pop();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Add expense')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        _CategoryField(value: _category, onChanged: (v) => setState(() => _category = v)),
        const SizedBox(height: 12),
        TextField(
          controller: _amount,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: const InputDecoration(labelText: 'Amount (₹)'),
        ),
        const SizedBox(height: 12),
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('Date'),
          subtitle: Text(DateFormat('d MMM y').format(_date)),
          trailing: const Icon(Icons.calendar_today_outlined),
          onTap: _busy ? null : _pickDate,
        ),
        TextField(controller: _vendor, decoration: const InputDecoration(labelText: 'Vendor (optional)')),
        const SizedBox(height: 12),
        TextField(controller: _description, decoration: const InputDecoration(labelText: 'Description (optional)')),
        const SizedBox(height: 12),
        OutlinedButton.icon(
          onPressed: _busy ? null : _pickInvoice,
          icon: const Icon(Icons.attach_file),
          label: Text(_invoice == null ? 'Attach invoice (optional)' : _invoice!.name, overflow: TextOverflow.ellipsis),
        ),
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
              : const Text('Save expense'),
        ),
      ]),
    );
  }
}

class AddRecurringScreen extends ConsumerStatefulWidget {
  const AddRecurringScreen({super.key});
  @override
  ConsumerState<AddRecurringScreen> createState() => _AddRecurringScreenState();
}

class _AddRecurringScreenState extends ConsumerState<AddRecurringScreen> {
  final _title = TextEditingController();
  final _amount = TextEditingController();
  final _vendor = TextEditingController();
  String? _category;
  int _day = 1;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _title.dispose();
    _amount.dispose();
    _vendor.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_busy) return;
    final amount = checkAmount(_amount.text);
    if (_category == null || _title.text.trim().isEmpty) {
      setState(() => _error = 'Choose a category and enter a title.');
      return;
    }
    if (amount.error != null) {
      setState(() => _error = amount.error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(accountingRepositoryProvider).addRecurring(
            categoryId: _category!,
            title: _title.text.trim(),
            amountPaise: amount.paise!,
            cron: monthlyCron(_day),
            vendorName: _vendor.text.trim().isEmpty ? null : _vendor.text.trim(),
          );
      ref.invalidate(recurringProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Recurring expense saved.')));
      Navigator.of(context).pop();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Add recurring expense')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        _CategoryField(value: _category, onChanged: (v) => setState(() => _category = v)),
        const SizedBox(height: 12),
        TextField(controller: _title, decoration: const InputDecoration(labelText: 'Title (e.g. Security salary)')),
        const SizedBox(height: 12),
        TextField(
          controller: _amount,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: const InputDecoration(labelText: 'Amount each month (₹)'),
        ),
        const SizedBox(height: 12),
        InputDecorator(
          decoration: const InputDecoration(labelText: 'Day of month'),
          child: DropdownButtonHideUnderline(
            child: DropdownButton<int>(
              isExpanded: true,
              value: _day,
              items: [for (var d = 1; d <= 28; d++) DropdownMenuItem(value: d, child: Text('$d'))],
              onChanged: (v) => setState(() => _day = v ?? _day),
            ),
          ),
        ),
        const SizedBox(height: 12),
        TextField(controller: _vendor, decoration: const InputDecoration(labelText: 'Vendor (optional)')),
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
              : const Text('Save'),
        ),
      ]),
    );
  }
}
