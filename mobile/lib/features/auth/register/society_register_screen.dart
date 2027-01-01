import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../shared/legal_links.dart';
import '../auth_widgets.dart';
import 'email_verification.dart';
import 'gps_capture.dart';
import 'register_widgets.dart';
import 'registration_repository.dart';
import 'registration_validation.dart';

/// Registers a new society and its first (super) admin.
class SocietyRegisterScreen extends ConsumerStatefulWidget {
  const SocietyRegisterScreen({super.key});
  @override
  ConsumerState<SocietyRegisterScreen> createState() => _SocietyRegisterScreenState();
}

class _SocietyRegisterScreenState extends ConsumerState<SocietyRegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _street = TextEditingController();
  final _city = TextEditingController();
  final _state = TextEditingController();
  final _pin = TextEditingController();
  final _flats = TextEditingController();
  final _adminName = TextEditingController();
  final _email = TextEditingController();
  final _mobile = TextEditingController();
  final _password = TextEditingController();
  final _confirm = TextEditingController();
  GeoPoint? _location;
  bool _locationMissing = false;
  bool _busy = false;
  String? _error;
  SocietyRegistered? _done;
  late final EmailVerification _emailVerification;

  @override
  void initState() {
    super.initState();
    _emailVerification = EmailVerification(ref.read(registrationRepositoryProvider));
  }

  @override
  void dispose() {
    _emailVerification.dispose();
    for (final c in [_name, _street, _city, _state, _pin, _flats, _adminName, _email, _mobile, _password, _confirm]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _submit() async {
    if (_busy) return;
    final fieldsOk = _form.currentState!.validate();
    setState(() => _locationMissing = _location == null);
    if (!fieldsOk || _location == null) {
      setState(() => _error = 'Some details need fixing. Check the highlighted fields.');
      return;
    }
    if (!_emailVerification.isVerifiedFor(_email.text)) {
      setState(() => _error = 'Verify your email with the code we sent first.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final done = await ref.read(registrationRepositoryProvider).registerSociety({
        'name': _name.text.trim(),
        'addressStreet': _street.text.trim(),
        'addressCity': _city.text.trim(),
        'addressState': _state.text.trim(),
        'addressPin': _pin.text.trim(),
        ..._location!.toJson(),
        'flatCountApprox': int.parse(_flats.text.trim()),
        'adminName': _adminName.text.trim(),
        'adminEmail': normalizeEmail(_email.text),
        'emailVerificationToken': _emailVerification.token,
        'adminMobile': cleanMobile(_mobile.text),
        'adminPassword': _password.text,
      });
      if (mounted) setState(() => _done = done);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = registrationError(e, society: true));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final done = _done;
    if (done != null) {
      return RegisterScaffold(title: 'Society registered', children: [
        RegistrationDone(
          headline: '${done.societyName} is set up',
          lines: [
            'You are its super admin: ${done.adminEmail}',
            if (done.aptCodePrefix != null) 'Flat codes will start with ${done.aptCodePrefix}.',
          ],
          note: done.pending
              ? approvalWaitMessage(society: true)
              : 'Next: add your flats, then invite residents from Admin > More > Invites.',
          pending: done.pending,
          email: normalizeEmail(_email.text),
          password: _password.text,
        ),
      ]);
    }
    return RegisterScaffold(
        title: 'Register your society',
        subtitle: 'We verify the location once, then you set up the founding admin.',
        children: [
      Form(
        key: _form,
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SectionTitle('Society'),
          TextFormField(
            controller: _name,
            textCapitalization: TextCapitalization.words,
            decoration: const InputDecoration(labelText: 'Society name', hintText: 'Green Valley Apartments'),
            validator: (v) => requiredText(v, 'society name', max: 200),
          ),
          gap,
          TextFormField(
            controller: _street,
            textCapitalization: TextCapitalization.words,
            decoration: const InputDecoration(labelText: 'Street address'),
            validator: (v) => requiredText(v, 'street address', max: 300),
          ),
          gap,
          Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: TextFormField(
                controller: _city,
                textCapitalization: TextCapitalization.words,
                decoration: const InputDecoration(labelText: 'City'),
                validator: (v) => requiredText(v, 'city', max: 100),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: TextFormField(
                controller: _state,
                textCapitalization: TextCapitalization.words,
                decoration: const InputDecoration(labelText: 'State'),
                validator: (v) => requiredText(v, 'state', max: 100),
              ),
            ),
          ]),
          gap,
          Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: TextFormField(
                controller: _pin,
                keyboardType: TextInputType.number,
                inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(6)],
                decoration: const InputDecoration(labelText: 'PIN code'),
                validator: validatePin,
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: TextFormField(
                controller: _flats,
                keyboardType: TextInputType.number,
                inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                decoration: const InputDecoration(labelText: 'Number of flats', helperText: 'Approximate'),
                validator: validateFlatCount,
              ),
            ),
          ]),
          const SizedBox(height: 16),
          GpsCapture(
            rationale: 'Stand at the society (the gate or main building) and capture its location. '
                'When residents join, their phone location is compared with this point so your admins '
                'can spot sign-ups from far away. We only read the location when you tap the button.',
            value: _location,
            allowManual: true,
            onChanged: (p) => setState(() {
              _location = p;
              if (p != null) _locationMissing = false;
            }),
          ),
          if (_locationMissing)
            Padding(
              padding: const EdgeInsets.only(top: 6),
              child: Text('Add the society location to continue.',
                  style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          const SizedBox(height: 16),
          const SectionTitle('Your admin account'),
          AccountFields(
            name: _adminName,
            email: _email,
            mobile: _mobile,
            password: _password,
            confirm: _confirm,
            emailVerification: _emailVerification,
          ),
          const SizedBox(height: 16),
          ErrorText(_error),
          FilledButton(
            onPressed: _busy ? null : _submit,
            child: _busy
                ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('Register society'),
          ),
          const LegalLinks(agree: true),
        ]),
      ),
    ]);
  }
}
