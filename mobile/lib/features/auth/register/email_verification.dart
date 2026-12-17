import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import 'registration_repository.dart';
import 'registration_validation.dart';

/// How the server compares emails: trimmed and lower-cased. One email = one account.
String normalizeEmail(String email) => email.trim().toLowerCase();

enum EmailVerifyStage { idle, sending, codeSent, confirming, verified }

/// State of proving one email address on a registration form: the server emails a code
/// (OTP purpose REGISTRATION), the code is exchanged for a token, and the token goes with
/// the registration. A verification only counts for the address it was done for.
class EmailVerification extends ChangeNotifier {
  EmailVerification(this._repo, {this.inviteToken});
  final RegistrationRepository _repo;

  /// W6: set when the address is an invite's, which the form only knows masked.
  final String? inviteToken;

  EmailVerifyStage stage = EmailVerifyStage.idle;
  String? error;
  String? _verifiedEmail;
  String? _codeSentTo;
  String? _token;

  /// The token to send as emailVerificationToken, once verified.
  String? get token => _token;

  bool isVerifiedFor(String typedEmail) =>
      stage == EmailVerifyStage.verified && _verifiedEmail == normalizeEmail(typedEmail) && _token != null;

  /// Call when the email field changes: a code or a verification is only good for its own address.
  void emailChanged(String typedEmail) {
    final email = normalizeEmail(typedEmail);
    if (stage == EmailVerifyStage.idle) return;
    if (stage == EmailVerifyStage.verified && _verifiedEmail == email) return;
    if ((stage == EmailVerifyStage.codeSent || stage == EmailVerifyStage.sending) && _codeSentTo == email) return;
    stage = EmailVerifyStage.idle;
    error = null;
    _verifiedEmail = null;
    _codeSentTo = null;
    _token = null;
    notifyListeners();
  }

  Future<void> sendCode(String typedEmail) async {
    if (stage == EmailVerifyStage.sending || stage == EmailVerifyStage.confirming) return;
    final invalid = inviteToken == null ? validateEmail(typedEmail) : null;
    if (invalid != null) {
      error = invalid;
      notifyListeners();
      return;
    }
    final email = normalizeEmail(typedEmail);
    stage = EmailVerifyStage.sending;
    error = null;
    notifyListeners();
    try {
      await (inviteToken == null ? _repo.sendEmailCode(email) : _repo.sendInviteCode(inviteToken!));
      _codeSentTo = email;
      stage = EmailVerifyStage.codeSent;
    } on ApiError catch (e) {
      stage = EmailVerifyStage.idle;
      error = e.message;
    }
    notifyListeners();
  }

  Future<void> confirm(String code, String typedEmail) async {
    if (stage != EmailVerifyStage.codeSent) return;
    final email = normalizeEmail(typedEmail);
    if (email != _codeSentTo) {
      emailChanged(typedEmail);
      return;
    }
    final digits = code.trim();
    if (digits.length < 4) {
      error = 'Enter the code from the email.';
      notifyListeners();
      return;
    }
    stage = EmailVerifyStage.confirming;
    error = null;
    notifyListeners();
    try {
      _token = await (inviteToken == null
          ? _repo.verifyEmailCode(email, digits)
          : _repo.verifyInviteCode(inviteToken!, digits));
      _verifiedEmail = email;
      stage = EmailVerifyStage.verified;
    } on ApiError catch (e) {
      stage = EmailVerifyStage.codeSent;
      error = e.status == 401 ? 'That code is wrong or has expired. Check it, or send a new one.' : e.message;
    }
    notifyListeners();
  }
}

/// Sits under the email field: send the code, enter it, see the tick.
class EmailVerifyBox extends StatefulWidget {
  const EmailVerifyBox({super.key, required this.controller, required this.email});
  final EmailVerification controller;
  final TextEditingController email;

  @override
  State<EmailVerifyBox> createState() => _EmailVerifyBoxState();
}

class _EmailVerifyBoxState extends State<EmailVerifyBox> {
  final _code = TextEditingController();

  @override
  void initState() {
    super.initState();
    widget.email.addListener(_onEmail);
  }

  @override
  void dispose() {
    widget.email.removeListener(_onEmail);
    _code.dispose();
    super.dispose();
  }

  void _onEmail() => widget.controller.emailChanged(widget.email.text);

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: widget.controller,
      builder: (context, _) {
        final c = widget.controller;
        final Widget body;
        switch (c.stage) {
          case EmailVerifyStage.verified:
            body = const Row(children: [
              Icon(Icons.check_circle, color: Colors.green, size: 18),
              SizedBox(width: 6),
              Text('Email verified'),
            ]);
          case EmailVerifyStage.codeSent:
          case EmailVerifyStage.confirming:
            final busy = c.stage == EmailVerifyStage.confirming;
            body = Row(children: [
              Expanded(
                child: TextField(
                  key: const Key('email-code'),
                  controller: _code,
                  keyboardType: TextInputType.number,
                  maxLength: 6,
                  decoration: const InputDecoration(labelText: 'Code from the email', counterText: ''),
                ),
              ),
              const SizedBox(width: 8),
              FilledButton(
                onPressed: busy ? null : () => c.confirm(_code.text, widget.email.text),
                child: busy
                    ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('Verify email'),
              ),
              TextButton(onPressed: busy ? null : () => c.sendCode(widget.email.text), child: const Text('Resend')),
            ]);
          case EmailVerifyStage.idle:
          case EmailVerifyStage.sending:
            final sending = c.stage == EmailVerifyStage.sending;
            body = Align(
              alignment: Alignment.centerLeft,
              child: OutlinedButton(
                onPressed: sending ? null : () => c.sendCode(widget.email.text),
                child: sending
                    ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('Email me a code'),
              ),
            );
        }
        return Padding(
          padding: const EdgeInsets.only(top: 8),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            body,
            if (c.error != null)
              Padding(
                padding: const EdgeInsets.only(top: 4),
                child: Text(c.error!, style: TextStyle(color: Theme.of(context).colorScheme.error, fontSize: 12)),
              ),
          ]),
        );
      },
    );
  }
}
