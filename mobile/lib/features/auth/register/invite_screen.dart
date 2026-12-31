import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/phone_verification.dart';
import '../../../core/theme.dart';
import '../../admin/people/invites_screen.dart' show roleLabel;
import '../../../shared/legal_links.dart';
import '../auth_widgets.dart';
import 'gps_capture.dart';
import 'email_verification.dart';
import 'mobile_verification.dart';
import 'register_widgets.dart';
import 'registration_repository.dart';
import 'registration_validation.dart';

/// Joins a society with an invite code from Admin > Invites.
/// First looks the code up so the person sees what they are joining, then shows the form
/// for that invite's role (resident or staff).
class InviteScreen extends ConsumerStatefulWidget {
  const InviteScreen({super.key, this.initialCode});

  /// A code or invite link handed over by the route (`?token=`), looked up straight away.
  final String? initialCode;

  @override
  ConsumerState<InviteScreen> createState() => _InviteScreenState();
}

class _InviteScreenState extends ConsumerState<InviteScreen> {
  final _code = TextEditingController();
  bool _busy = false;
  String? _error;
  String? _token;
  InviteInfo? _info;

  @override
  void initState() {
    super.initState();
    final initial = widget.initialCode;
    if (initial != null && initial.isNotEmpty) {
      _code.text = initial;
      WidgetsBinding.instance.addPostFrameCallback((_) => _lookup());
    }
  }

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  Future<void> _lookup() async {
    if (_busy) return;
    final token = parseInviteToken(_code.text);
    if (token == null) {
      setState(() => _error = _code.text.trim().isEmpty
          ? 'Paste or type the invite code your admin sent you.'
          : 'That is not an invite code. It looks like 1b9d6bcd-bbfd-4b2d-9b5d-ab8dfbbd4bed.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final info = await ref.read(registrationRepositoryProvider).inviteInfo(token);
      if (!mounted) return;
      if (inviteKindFor(info.role) == null) {
        setState(() => _error = 'This invite is for a role the app does not support yet. Please use the website.');
        return;
      }
      setState(() {
        _token = token;
        _info = info;
      });
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = inviteLookupError(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _startOver() => setState(() {
        _token = null;
        _info = null;
        _error = null;
      });

  @override
  Widget build(BuildContext context) {
    final info = _info;
    final token = _token;
    if (info != null && token != null) {
      return inviteKindFor(info.role) == InviteKind.resident
          ? ResidentInviteForm(token: token, info: info, onBack: _startOver)
          : StaffInviteForm(token: token, info: info, onBack: _startOver);
    }
    return RegisterScaffold(title: 'Join with an invite', children: [
      const Text('Your society admin creates an invite in Admin > More > Invites and sends you the code. '
          'Paste the code or the whole invite link here.'),
      const SizedBox(height: 16),
      TextField(
        controller: _code,
        autocorrect: false,
        enableSuggestions: false,
        maxLines: 2,
        minLines: 1,
        decoration: const InputDecoration(labelText: 'Invite code'),
        onSubmitted: (_) => _lookup(),
      ),
      const SizedBox(height: 12),
      ErrorText(_error),
      FilledButton(
        onPressed: _busy ? null : _lookup,
        child: _busy
            ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
            : const Text('Continue'),
      ),
    ]);
  }
}

/// "You are joining X as Y" at the top of both forms.
class _InviteSummary extends StatelessWidget {
  const _InviteSummary(this.info);
  final InviteInfo info;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: const Color(0xFFDDF0E6),
        borderRadius: BorderRadius.circular(AppRadii.card),
        border: Border.all(color: const Color(0xFFB9DDC9)),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Text("You're invited to",
            style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: AppColors.action)),
        const SizedBox(height: 4),
        Text(
          [info.societyName ?? 'Your society', if (info.flatNumber != null) 'Flat ${info.flatNumber}'].join(' · '),
          style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, color: AppColors.text, letterSpacing: -0.3),
        ),
        const SizedBox(height: 6),
        Text.rich(
          TextSpan(children: [
            const TextSpan(text: 'Role assigned: '),
            TextSpan(text: roleLabel(info.role), style: const TextStyle(fontWeight: FontWeight.w700)),
            const TextSpan(text: ' · set by the inviting admin'),
          ]),
          style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted),
        ),
        const SizedBox(height: 4),
        const Text('Invites are single use.', style: TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
      ]),
    );
  }
}

class StaffInviteForm extends ConsumerStatefulWidget {
  const StaffInviteForm({super.key, required this.token, required this.info, required this.onBack});
  final String token;
  final InviteInfo info;
  final VoidCallback onBack;
  @override
  ConsumerState<StaffInviteForm> createState() => _StaffInviteFormState();
}

class _StaffInviteFormState extends ConsumerState<StaffInviteForm> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _email = TextEditingController();
  final _mobile = TextEditingController();
  final _password = TextEditingController();
  final _confirm = TextEditingController();
  // Created in initState, not lazily: a lazy first read in dispose() would use ref after disposal.
  late final MobileVerification _verification;
  late final EmailVerification _emailVerification;
  bool get _smsRequired => ref.read(smsVerificationRequiredProvider).valueOrNull ?? false;
  bool _busy = false;
  AdminRegistered? _done;
  GeoPoint? _location;
  String? _error;

  @override
  void initState() {
    super.initState();
    _verification = MobileVerification(ref.read(phoneVerifierProvider));
    final masked = widget.info.maskedEmail;
    if (masked != null) _email.text = masked;
    _emailVerification = EmailVerification(ref.read(registrationRepositoryProvider),
        inviteToken: masked == null ? null : widget.token);
  }

  @override
  void dispose() {
    for (final c in [_name, _email, _mobile, _password, _confirm]) {
      c.dispose();
    }
    _verification.dispose();
    _emailVerification.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_busy || !_form.currentState!.validate()) return;
    if (!_emailVerification.isVerifiedFor(_email.text)) {
      setState(() => _error = 'Verify your email with the code we sent first.');
      return;
    }
    if (_smsRequired && !_verification.isVerifiedFor(_mobile.text)) {
      setState(() => _error = 'Verify your mobile number with the SMS code first.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final done = await ref.read(registrationRepositoryProvider).registerAdmin({
        'token': widget.token,
        'fullName': _name.text.trim(),
        if (widget.info.maskedEmail == null) 'email': normalizeEmail(_email.text),
        'emailVerificationToken': _emailVerification.token,
        'mobile': cleanMobile(_mobile.text),
        if (_smsRequired) 'mobileVerificationToken': _verification.token,
        'password': _password.text,
        if (_location != null) ..._location!.toJson(),
      });
      if (mounted) setState(() => _done = done);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = registrationError(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final done = _done;
    if (done != null) {
      return RegisterScaffold(title: 'Account created', children: [
        RegistrationDone(
          headline: 'Welcome to ${widget.info.societyName ?? 'your society'}',
          lines: ['You joined as ${roleLabel(widget.info.role)}.'],
          note: done.pending ? approvalWaitMessage(staff: true) : null,
          pending: done.pending,
          email: done.email ?? normalizeEmail(_email.text),
          password: _password.text,
        ),
      ]);
    }
    return RegisterScaffold(
        title: widget.info.role == 'RESIDENT' ? 'Resident invite' : 'Admin invite',
        onBack: widget.onBack,
        top: _InviteSummary(widget.info),
        children: [
      Form(
        key: _form,
        child: AccountFields(
          name: _name,
          email: _email,
          mobile: _mobile,
          password: _password,
          confirm: _confirm,
          emailVerification: _emailVerification,
          emailLocked: widget.info.maskedEmail != null,
          verification: ref.watch(smsVerificationRequiredProvider).valueOrNull == true ? _verification : null,
        ),
      ),
      const SizedBox(height: 16),
      GpsCapture(
        rationale: 'Optional. An admin of the society approves every staff account, and your location '
            'helps them check that it is you. We only read it when you tap the button.',
        value: _location,
        onChanged: (p) => setState(() => _location = p),
      ),
      const SizedBox(height: 16),
      ErrorText(_error),
      FilledButton(
        onPressed: _busy ? null : _submit,
        child: _busy
            ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
            : const Text('Create account'),
      ),
      const LegalLinks(agree: true),
    ]);
  }
}

const _ownership = [('OWNER', 'Owner'), ('TENANT', 'Tenant'), ('FAMILY', 'Family member')];

class ResidentInviteForm extends ConsumerStatefulWidget {
  const ResidentInviteForm({super.key, required this.token, required this.info, required this.onBack});
  final String token;
  final InviteInfo info;
  final VoidCallback onBack;
  @override
  ConsumerState<ResidentInviteForm> createState() => _ResidentInviteFormState();
}

class _ResidentInviteFormState extends ConsumerState<ResidentInviteForm> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _email = TextEditingController();
  final _mobile = TextEditingController();
  final _password = TextEditingController();
  final _confirm = TextEditingController();
  // Created in initState, not lazily: a lazy first read in dispose() would use ref after disposal.
  late final MobileVerification _verification;
  late final EmailVerification _emailVerification;
  bool get _smsRequired => ref.read(smsVerificationRequiredProvider).valueOrNull ?? false;
  String _ownershipType = 'OWNER';
  DateTime? _moveIn;
  bool _moveInMissing = false;
  GeoPoint? _location;
  bool _skipLocation = false;
  bool _locationMissing = false;
  bool _busy = false;
  String? _error;
  ResidentRegistered? _done;

  @override
  void initState() {
    super.initState();
    _verification = MobileVerification(ref.read(phoneVerifierProvider));
    final masked = widget.info.maskedEmail;
    if (masked != null) _email.text = masked;
    _emailVerification = EmailVerification(ref.read(registrationRepositoryProvider),
        inviteToken: masked == null ? null : widget.token);
  }

  @override
  void dispose() {
    for (final c in [_name, _email, _mobile, _password, _confirm]) {
      c.dispose();
    }
    _verification.dispose();
    _emailVerification.dispose();
    super.dispose();
  }

  Future<void> _pickMoveIn() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _moveIn ?? now,
      firstDate: DateTime(now.year - 50),
      lastDate: DateTime(now.year + 1, now.month, now.day),
    );
    if (picked != null) {
      setState(() {
        _moveIn = picked;
        _moveInMissing = false;
      });
    }
  }

  Future<void> _submit() async {
    if (_busy) return;
    final fieldsOk = _form.currentState!.validate();
    setState(() {
      _moveInMissing = _moveIn == null;
      _locationMissing = _location == null && !_skipLocation;
    });
    if (!fieldsOk || _moveInMissing || _locationMissing) {
      setState(() => _error = 'Some details need fixing. Check the highlighted fields.');
      return;
    }
    if (!_emailVerification.isVerifiedFor(_email.text)) {
      setState(() => _error = 'Verify your email with the code we sent first.');
      return;
    }
    if (_smsRequired && !_verification.isVerifiedFor(_mobile.text)) {
      setState(() => _error = 'Verify your mobile number with the SMS code first.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final done = await ref.read(registrationRepositoryProvider).registerResident({
        'token': widget.token,
        'fullName': _name.text.trim(),
        if (widget.info.maskedEmail == null) 'email': normalizeEmail(_email.text),
        'emailVerificationToken': _emailVerification.token,
        'mobile': cleanMobile(_mobile.text),
        if (_smsRequired) 'mobileVerificationToken': _verification.token,
        'password': _password.text,
        'ownershipType': _ownershipType,
        'moveInDate': DateFormat('yyyy-MM-dd').format(_moveIn!),
        if (_location != null && !_skipLocation) ..._location!.toJson(),
      });
      if (mounted) setState(() => _done = done);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = registrationError(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final done = _done;
    if (done != null) {
      return RegisterScaffold(title: 'Account created', children: [
        RegistrationDone(
          headline: 'Welcome to ${widget.info.societyName ?? 'your society'}',
          lines: [
            if (widget.info.flatNumber != null) 'Flat ${widget.info.flatNumber}',
            if (done.aptCode != null) 'Your resident code is ${done.aptCode}.',
          ],
          note: done.pending ? approvalWaitMessage() : locationMatchMessage(done.locationMatch),
          pending: done.pending,
          email: done.email,
          password: _password.text,
        ),
      ]);
    }
    final errorStyle = TextStyle(color: Theme.of(context).colorScheme.error);
    return RegisterScaffold(
        title: widget.info.role == 'RESIDENT' ? 'Resident invite' : 'Admin invite',
        onBack: widget.onBack,
        top: _InviteSummary(widget.info),
        children: [
      Form(
        key: _form,
        child: AccountFields(
          name: _name,
          email: _email,
          mobile: _mobile,
          password: _password,
          confirm: _confirm,
          emailVerification: _emailVerification,
          emailLocked: widget.info.maskedEmail != null,
          verification: ref.watch(smsVerificationRequiredProvider).valueOrNull == true ? _verification : null,
        ),
      ),
      const SizedBox(height: 16),
      const SectionTitle('Your stay'),
      SegmentedButton<String>(
        segments: [for (final o in _ownership) ButtonSegment(value: o.$1, label: Text(o.$2))],
        selected: {_ownershipType},
        onSelectionChanged: (s) => setState(() => _ownershipType = s.first),
      ),
      gap,
      OutlinedButton.icon(
        onPressed: _pickMoveIn,
        icon: const Icon(Icons.event),
        label: Text(_moveIn == null ? 'Choose move-in date' : 'Moved in ${DateFormat('d MMM yyyy').format(_moveIn!)}'),
      ),
      if (_moveInMissing) Padding(padding: const EdgeInsets.only(top: 6), child: Text('Choose your move-in date.', style: errorStyle)),
      const SizedBox(height: 16),
      if (_skipLocation)
        Card(
          margin: EdgeInsets.zero,
          child: ListTile(
            leading: const Icon(Icons.location_off_outlined),
            title: const Text('No location will be sent'),
            subtitle: const Text('Your society admin will have to approve your account before you can sign in.'),
            trailing: TextButton(onPressed: () => setState(() => _skipLocation = false), child: const Text('Add')),
          ),
        )
      else ...[
        GpsCapture(
          rationale: 'Capture your location while you are at the society. It is compared once with the '
              'society address so your admin knows the sign-up came from the building. '
              'We only read it when you tap the button.',
          value: _location,
          onChanged: (p) => setState(() {
            _location = p;
            if (p != null) _locationMissing = false;
          }),
        ),
        if (_location == null)
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: () => setState(() {
                _skipLocation = true;
                _locationMissing = false;
              }),
              child: const Text('Continue without location'),
            ),
          ),
      ],
      if (_locationMissing)
        Text('Capture your location, or choose to continue without it.', style: errorStyle),
      const SizedBox(height: 16),
      ErrorText(_error),
      FilledButton(
        onPressed: _busy ? null : _submit,
        child: _busy
            ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
            : const Text('Create account'),
      ),
      const LegalLinks(agree: true),
    ]);
  }
}
