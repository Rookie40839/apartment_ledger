import 'package:file_picker/file_picker.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/storage_upload.dart';
import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../../shared/eyebrow_label.dart';
import '../../auth/session_provider.dart';
import '../../helpdesk/attachment_uploader.dart' show PickedPhoto, contentTypeFor;
import 'payment_details_validation.dart';
import 'settings_repository.dart';
import '../../../shared/chrome.dart';

const maxQrBytes = 1024 * 1024;

/// The QR image as the server accepts it: PNG or JPEG, at most 1 MB. Throws [ApiError] otherwise.
PickedPhoto checkQrImage(String name, Uint8List bytes) {
  final type = contentTypeFor(name);
  if (type != 'image/png' && type != 'image/jpeg') throw const ApiError('Please choose a PNG or JPEG image.');
  if (bytes.isEmpty) throw const ApiError('That image is empty.');
  if (bytes.length > maxQrBytes) throw const ApiError('That image is larger than 1 MB.');
  return PickedPhoto(name: name, contentType: type!, bytes: bytes);
}

/// Picks the QR image and uploads it straight to storage with a short-lived link, like AttachmentUploader.
class QrUploader {
  QrUploader(this._repo);
  final SettingsRepository _repo;

  /// Returns null if the user backs out.
  Future<PickedPhoto?> pick() async {
    final file = await FilePicker.pickFile(type: FileType.image);
    return file == null ? null : checkQrImage(file.name, await file.readAsBytes());
  }

  /// Uploads [image] and returns the storage key to save with the details.
  Future<String> upload(PickedPhoto image) async {
    final target = await _repo.qrUploadTarget(image.contentType, image.bytes.length);
    await putToPresignedUrl(target.url, image.bytes, image.contentType);
    return target.s3Key;
  }
}

final qrUploaderProvider = Provider<QrUploader>((ref) => QrUploader(ref.watch(settingsRepositoryProvider)));

/// M2: the society's own UPI ID, bank account and QR image. Society admins edit; other staff read.
class PaymentDetailsScreen extends ConsumerWidget {
  const PaymentDetailsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canEdit = ref.watch(sessionProvider).valueOrNull?.role.canEditPaymentDetails ?? false;
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Payment details')),
      // Saving replaces every field, so the form appears only once the saved values have loaded.
      body: AsyncBody<PaymentDetails>(
        value: ref.watch(adminPaymentDetailsProvider),
        onRetry: () => ref.invalidate(adminPaymentDetailsProvider),
        data: (d) => canEdit ? _Form(initial: d) : _View(details: d),
      ),
    );
  }
}

class _View extends StatelessWidget {
  const _View({required this.details});
  final PaymentDetails details;

  @override
  Widget build(BuildContext context) {
    final d = details;
    final rows = [
      ('Payee name', d.payeeName),
      ('UPI ID', d.upiVpa),
      ('Bank account name', d.bankAccountName),
      ('Account number', d.bankAccountNumber),
      ('IFSC', d.ifsc),
      ('Bank name', d.bankName),
    ];
    return ListView(padding: const EdgeInsets.all(16), children: [
      const Text('Only a society admin can change these.', style: TextStyle(color: AppColors.textMuted)),
      const SizedBox(height: 12),
      Card(
        child: Column(children: [
          for (final (i, (label, value)) in rows.indexed) ...[
            if (i > 0) const Divider(height: 1),
            ListTile(title: Text(label), subtitle: Text(value.isEmpty ? 'Not set' : value)),
          ],
        ]),
      ),
      if (d.upiQrUrl != null) ...[const SizedBox(height: 16), _Qr(Image.network(d.upiQrUrl!, errorBuilder: _qrError))],
    ]);
  }
}

Widget _qrError(BuildContext _, Object __, StackTrace? ___) =>
    const Center(child: Text('Could not load the QR image.', style: TextStyle(color: AppColors.textMuted)));

class _Qr extends StatelessWidget {
  const _Qr(this.image);
  final Widget image;
  @override
  Widget build(BuildContext context) => Center(child: SizedBox(width: 200, height: 200, child: image));
}

class _Form extends ConsumerStatefulWidget {
  const _Form({required this.initial});
  final PaymentDetails initial;
  @override
  ConsumerState<_Form> createState() => _FormState();
}

class _FormState extends ConsumerState<_Form> {
  late final _payee = TextEditingController(text: widget.initial.payeeName);
  late final _upi = TextEditingController(text: widget.initial.upiVpa);
  late final _accountName = TextEditingController(text: widget.initial.bankAccountName);
  late final _account = TextEditingController(text: widget.initial.bankAccountNumber);
  late final _ifsc = TextEditingController(text: widget.initial.ifsc);
  late final _bank = TextEditingController(text: widget.initial.bankName);
  late String _qrKey = widget.initial.upiQrS3Key;
  late String _savedQrKey = widget.initial.upiQrS3Key;
  late String? _savedQrUrl = widget.initial.upiQrUrl;
  Uint8List? _picked; // a QR image uploaded but not saved yet
  Map<String, String> _errors = const {};
  String? _error;
  bool _busy = false;

  @override
  void dispose() {
    for (final c in [_payee, _upi, _accountName, _account, _ifsc, _bank]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _run(Future<void> Function() action) async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pickQr() => _run(() async {
        final uploader = ref.read(qrUploaderProvider);
        final image = await uploader.pick();
        if (image == null) return;
        final key = await uploader.upload(image);
        if (!mounted) return;
        setState(() {
          _picked = image.bytes;
          _qrKey = key;
        });
      });

  Future<void> _save() async {
    final check = checkPaymentDetails(PaymentDetails(
      payeeName: _payee.text,
      upiVpa: _upi.text,
      bankAccountName: _accountName.text,
      bankAccountNumber: _account.text,
      ifsc: _ifsc.text,
      bankName: _bank.text,
      upiQrS3Key: _qrKey,
    ));
    setState(() => _errors = check.errors);
    if (check.details == null) return;
    await _run(() async {
      final saved = await ref.read(settingsRepositoryProvider).savePaymentDetails(check.details!);
      if (!mounted) return;
      setState(() {
        _account.text = saved.bankAccountNumber;
        _ifsc.text = saved.ifsc;
        _savedQrKey = saved.upiQrS3Key;
        _savedQrUrl = saved.upiQrUrl;
      });
      ref.invalidate(societyCanBePaidProvider);
      ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Payment details saved. Residents see them on their bills.')));
    });
  }

  Widget _field(String key, TextEditingController controller, String label, {String? help, TextInputType? keyboard}) =>
      Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: TextField(
          controller: controller,
          enabled: !_busy,
          keyboardType: keyboard,
          autocorrect: false,
          decoration: InputDecoration(labelText: label, helperText: help, errorText: _errors[key]),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final changed = _qrKey != _savedQrKey;
    return ListView(padding: const EdgeInsets.all(16), children: [
      const Text('Residents pay this UPI ID or bank account directly and enter the UTR. '
          'Check every digit: the money goes wherever these details point.'),
      const SizedBox(height: 16),
      _field('payeeName', _payee, 'Payee name', help: 'The name residents see in their UPI app'),
      _field('upiVpa', _upi, 'UPI ID', help: 'For example society@okaxis', keyboard: TextInputType.emailAddress),
      _field('bankAccountName', _accountName, 'Bank account name'),
      _field('bankAccountNumber', _account, 'Account number', keyboard: TextInputType.number),
      _field('ifsc', _ifsc, 'IFSC', help: 'For example HDFC0001234'),
      _field('bankName', _bank, 'Bank name'),
      const EyebrowLabel('UPI QR image'),
      const SizedBox(height: 8),
      if (_qrKey.isEmpty)
        const Text('No QR image.', style: TextStyle(color: AppColors.textMuted))
      else if (changed && _picked != null)
        _Qr(Image.memory(_picked!, errorBuilder: _qrError))
      else if (_savedQrUrl != null)
        _Qr(Image.network(_savedQrUrl!, errorBuilder: _qrError)),
      if (changed)
        const Padding(
          padding: EdgeInsets.only(top: 8),
          child: Text('Not saved yet. Save to show this change to residents.', style: TextStyle(fontSize: 12)),
        ),
      Row(children: [
        TextButton.icon(
          onPressed: _busy ? null : _pickQr,
          icon: const Icon(Icons.qr_code_2),
          label: Text(_qrKey.isEmpty ? 'Add QR image' : 'Change QR image'),
        ),
        if (_qrKey.isNotEmpty)
          TextButton(onPressed: _busy ? null : () => setState(() => _qrKey = ''), child: const Text('Remove')),
      ]),
      const Text('PNG or JPEG, up to 1 MB.', style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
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
            : const Text('Save payment details'),
      ),
    ]);
  }
}
