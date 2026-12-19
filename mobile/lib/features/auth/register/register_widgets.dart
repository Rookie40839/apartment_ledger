import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/theme.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';
import '../auth_widgets.dart';
import '../session_provider.dart';
import 'email_verification.dart';
import 'mobile_verification.dart';
import 'registration_validation.dart';

/// Scaffold for the public registration screens: back to login, centred, width-limited.
class RegisterScaffold extends StatelessWidget {
  const RegisterScaffold({super.key, required this.title, required this.children, this.onBack, this.subtitle, this.top});
  final String title;
  final String? subtitle;
  final List<Widget> children;
  final VoidCallback? onBack;

  /// Shown between the title and the form card, such as the invite summary.
  final Widget? top;

  @override
  Widget build(BuildContext context) {
    // AUTH-02..04: the tilted welcome header, a back button with the page name, the large
    // title, then the form in a white card.
    return Scaffold(
      body: SingleChildScrollView(
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const AuthHeader(subtitle: 'Society accounts, dues and community, in one ledger.', height: 250),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 480),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: staggered([
                  Row(children: [
                    Material(
                      color: Colors.white,
                      shape: const CircleBorder(side: BorderSide(color: AppColors.border)),
                      child: InkWell(
                        customBorder: const CircleBorder(),
                        onTap: onBack ?? () => context.go('/login'),
                        child: const Padding(
                          padding: EdgeInsets.all(9),
                          child: Icon(LucideIcons.chevronLeft, size: 18, semanticLabel: 'Back'),
                        ),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Text(title, style: const TextStyle(fontSize: 13, color: AppColors.textMuted)),
                  ]),
                  const SizedBox(height: 14),
                  PageHeader(title: title, subtitle: subtitle),
                  if (top != null) ...[top!, const SizedBox(height: 12)],
                  AppCard(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: children),
                  ),
                ])),
              ),
            ),
          ),
        ]),
      ),
    );
  }
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key});
  final String text;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 8, bottom: 8),
        child: Text(text, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: AppColors.text)),
      );
}

const gap = SizedBox(height: 12);

/// Name, email, mobile, password and confirmation: the account part every form shares.
class AccountFields extends StatelessWidget {
  const AccountFields({
    super.key,
    required this.name,
    required this.email,
    required this.mobile,
    required this.password,
    required this.confirm,
    required this.emailVerification,
    this.verification,
    this.emailLocked = false,
  });
  /// W6: the address comes from the invite, masked, and cannot be changed.
  final bool emailLocked;
  /// Proves the email before the account is created (the server requires it).
  final EmailVerification emailVerification;
  /// Present when the server requires the mobile number to be verified by SMS.
  final MobileVerification? verification;
  final TextEditingController name;
  final TextEditingController email;
  final TextEditingController mobile;
  final TextEditingController password;
  final TextEditingController confirm;

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      TextFormField(
        controller: name,
        textCapitalization: TextCapitalization.words,
        autofillHints: const [AutofillHints.name],
        decoration: const InputDecoration(labelText: 'Full name'),
        validator: (v) => requiredText(v, 'full name', max: 200),
      ),
      gap,
      TextFormField(
        controller: email,
        keyboardType: TextInputType.emailAddress,
        autocorrect: false,
        autofillHints: const [AutofillHints.email],
        readOnly: emailLocked,
        decoration: InputDecoration(
          labelText: 'Email',
          helperText: emailLocked ? 'The invite was sent here, so only this address can register' : 'You will sign in with this',
          helperMaxLines: 2,
          suffixIcon: emailLocked ? const Icon(Icons.lock_outline, size: 18) : null,
        ),
        validator: emailLocked ? null : validateEmail,
      ),
      EmailVerifyBox(controller: emailVerification, email: email),
      gap,
      TextFormField(
        controller: mobile,
        keyboardType: TextInputType.phone,
        autofillHints: const [AutofillHints.telephoneNumber],
        decoration: const InputDecoration(labelText: 'Mobile number', hintText: '98765 43210'),
        validator: validateMobile,
      ),
      if (verification != null) MobileVerifyBox(controller: verification!, mobile: mobile),
      gap,
      TextFormField(
        controller: password,
        obscureText: true,
        autofillHints: const [AutofillHints.newPassword],
        decoration: const InputDecoration(labelText: 'Password', helperText: 'At least 8 characters'),
        validator: validatePassword,
      ),
      gap,
      TextFormField(
        controller: confirm,
        obscureText: true,
        decoration: const InputDecoration(labelText: 'Confirm password'),
        validator: (v) => validatePasswordConfirm(v, password.text),
      ),
    ]);
  }
}

/// Shown after a successful registration. The email was verified before submitting and the
/// account is ACTIVE, so we can sign straight in with the credentials just entered.
class RegistrationDone extends ConsumerStatefulWidget {
  const RegistrationDone({
    super.key,
    required this.headline,
    required this.lines,
    required this.email,
    required this.password,
    this.note,
    this.pending = false,
  });
  final String headline;
  final List<String> lines;
  final String email;
  final String password;
  final String? note;

  /// The account waits for approval: no "Sign in now", which would only be refused.
  final bool pending;

  @override
  ConsumerState<RegistrationDone> createState() => _RegistrationDoneState();
}

class _RegistrationDoneState extends ConsumerState<RegistrationDone> {
  bool _busy = false;
  String? _error;

  Future<void> _signIn() async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      // On success the router sends the new session to its home screen.
      await ref.read(sessionProvider.notifier).login(widget.email, widget.password);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = '${e.message} You can still sign in from the login screen.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      Icon(widget.pending ? Icons.hourglass_top : Icons.check_circle, color: AppColors.accent, size: 64),
      gap,
      Text(widget.headline, textAlign: TextAlign.center, style: Theme.of(context).textTheme.headlineSmall),
      gap,
      for (final l in widget.lines)
        Padding(padding: const EdgeInsets.only(bottom: 4), child: Text(l, textAlign: TextAlign.center)),
      if (widget.note != null) ...[
        gap,
        Card(
          margin: EdgeInsets.zero,
          child: Padding(padding: const EdgeInsets.all(12), child: Text(widget.note!)),
        ),
      ],
      const SizedBox(height: 24),
      if (!widget.pending) ...[
        ErrorText(_error),
        FilledButton(
          onPressed: _busy ? null : _signIn,
          child: _busy
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Text('Sign in now'),
        ),
      ],
      TextButton(onPressed: () => context.go('/login'), child: const Text('Back to login')),
    ]);
  }
}
