import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import 'account_status_screen.dart';
import '../../core/theme.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';
import 'auth_tabs.dart';
import 'auth_widgets.dart';
import 'session_provider.dart';

/// DS3 (AUTH-01): dark welcome header, then Resident / Admin / Register society. The two sign-in
/// tabs share one form (password, or a code sent by email). Register lists the three ways to join.
class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key});

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  AuthTab _tab = AuthTab.resident;
  bool _touched = false;

  @override
  void initState() {
    super.initState();
    SignInTabMemory.read().then((tab) {
      if (mounted && !_touched) setState(() => _tab = tab);
    });
  }

  void _select(AuthTab tab) {
    setState(() {
      _touched = true;
      _tab = tab;
    });
    if (tab != AuthTab.register) SignInTabMemory.save(tab);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SingleChildScrollView(
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const AuthHeader(subtitle: 'Society accounts, dues and community, in one ledger.'),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 440),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  AuthTabs(selected: _tab, onChanged: _select),
                  const SizedBox(height: 18),
                  AnimatedSwitcher(
                    duration: Motion.enabled(context) ? const Duration(milliseconds: 240) : Duration.zero,
                    child: _tab == AuthTab.register
                        ? const _RegisterPanel(key: ValueKey('register'))
                        : const _LoginPanel(key: ValueKey('login')),
                  ),
                ]),
              ),
            ),
          ),
        ]),
      ),
    );
  }
}

class _LoginPanel extends StatefulWidget {
  const _LoginPanel({super.key});

  @override
  State<_LoginPanel> createState() => _LoginPanelState();
}

class _LoginPanelState extends State<_LoginPanel> {
  bool _code = false;

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const PageHeader(
        title: 'Welcome back',
        subtitle: "Log in to see your flat's dues, ledger and society updates.",
      ),
      AppCard(
        child: AnimatedSize(
          duration: const Duration(milliseconds: 220),
          alignment: Alignment.topCenter,
          child: _code ? const _CodeTab() : const _PasswordTab(),
        ),
      ),
      const SizedBox(height: 16),
      const Row(children: [
        Expanded(child: Divider()),
        Padding(
          padding: EdgeInsets.symmetric(horizontal: 12),
          child: Text('OR', style: TextStyle(fontSize: 11, letterSpacing: 1, color: AppColors.textMuted)),
        ),
        Expanded(child: Divider()),
      ]),
      const SizedBox(height: 16),
      OutlinedButton.icon(
        style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(50), backgroundColor: Colors.white),
        onPressed: () => setState(() => _code = !_code),
        icon: Icon(_code ? LucideIcons.keyRound : LucideIcons.smartphone, size: 18),
        label: Text(_code ? 'Use your password instead' : 'Email OTP instead'),
      ),
    ]);
  }
}

class _RegisterPanel extends StatelessWidget {
  const _RegisterPanel({super.key});

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const PageHeader(
        title: 'Get set up',
        subtitle: 'Pick the path that matches your role. Each invite link is single use.',
      ),
      NavCard(
        icon: Icons.apartment,
        dark: true,
        title: 'Register your society',
        subtitle: 'Secretary or founding admin',
        onTap: () => context.go('/register/society'),
      ),
      NavCard(
        icon: Icons.shield_outlined,
        title: 'Join as an admin',
        subtitle: 'From an admin invite link or code',
        onTap: () => context.go('/register/admin'),
      ),
      NavCard(
        icon: Icons.home_outlined,
        title: 'Accept resident invite',
        subtitle: 'Flat invite from your admin',
        onTap: () => context.go('/register/resident'),
      ),
    ]);
  }
}

class _PasswordTab extends ConsumerStatefulWidget {
  const _PasswordTab();
  @override
  ConsumerState<_PasswordTab> createState() => _PasswordTabState();
}

class _PasswordTabState extends ConsumerState<_PasswordTab> {
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _hidden = true;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_busy) return;
    if (_email.text.trim().isEmpty || _password.text.isEmpty) {
      setState(() => _error = 'Enter your email and password.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(sessionProvider.notifier).login(_email.text, _password.text);
    } on ApiError catch (e) {
      final status = accountStatusLocation(e);
      if (status != null && mounted) {
        context.go(status); // FT6: pending or rejected accounts get their own screen
      } else if (mounted) {
        setState(() => _error = e.message);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const FieldLabel('Email'),
      TextField(
        controller: _email,
        keyboardType: TextInputType.emailAddress,
        autofillHints: const [AutofillHints.email],
        decoration: const InputDecoration(hintText: 'priya.rao@example.com'),
      ),
      const SizedBox(height: 12),
      const FieldLabel('Password'),
      TextField(
        controller: _password,
        obscureText: _hidden,
        autofillHints: const [AutofillHints.password],
        decoration: InputDecoration(
          hintText: 'Your password',
          suffixIcon: IconButton(
            tooltip: _hidden ? 'Show password' : 'Hide password',
            icon: Icon(_hidden ? LucideIcons.eye : LucideIcons.eyeOff, size: 18),
            onPressed: () => setState(() => _hidden = !_hidden),
          ),
        ),
        onSubmitted: (_) => _submit(),
      ),
      Align(
        alignment: Alignment.centerRight,
        child: TextButton(
          onPressed: () => context.go('/forgot'),
          child: const Text('Forgot password?', style: TextStyle(fontWeight: FontWeight.w700)),
        ),
      ),
      ErrorText(_error),
      PressScale(
        child: FilledButton(
          style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(50)),
          onPressed: _busy ? null : _submit,
          child: _busy ? const _Spinner() : const Text('Log in'),
        ),
      ),
    ]);
  }
}

class _CodeTab extends ConsumerStatefulWidget {
  const _CodeTab();
  @override
  ConsumerState<_CodeTab> createState() => _CodeTabState();
}

class _CodeTabState extends ConsumerState<_CodeTab> {
  final _email = TextEditingController();
  final _code = TextEditingController();
  bool _busy = false;
  bool _sent = false;
  String? _error;

  @override
  void dispose() {
    _email.dispose();
    _code.dispose();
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
      final status = accountStatusLocation(e);
      if (status != null && mounted) {
        context.go(status); // FT6: pending or rejected accounts get their own screen
      } else if (mounted) {
        setState(() => _error = e.message);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _send() => _run(() async {
        if (_email.text.trim().isEmpty) throw const ApiError('Enter your email.');
        await ref.read(sessionProvider.notifier).sendOtp(_email.text);
        if (mounted) setState(() => _sent = true);
      });

  Future<void> _verify() => _run(() async {
        if (_code.text.trim().isEmpty) throw const ApiError('Enter the code from your email.');
        await ref.read(sessionProvider.notifier).loginWithOtp(_email.text, _code.text);
      });

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const FieldLabel('Email'),
      TextField(
        controller: _email,
        enabled: !_sent,
        keyboardType: TextInputType.emailAddress,
        decoration: const InputDecoration(hintText: 'priya.rao@example.com'),
      ),
      if (_sent) ...[
        const SizedBox(height: 12),
        TextField(
          controller: _code,
          keyboardType: TextInputType.number,
          decoration: const InputDecoration(
            labelText: 'Code',
            helperText: 'If the email is registered, a code is on its way.',
          ),
          onSubmitted: (_) => _verify(),
        ),
      ],
      const SizedBox(height: 12),
      ErrorText(_error),
      SizedBox(
        width: double.infinity,
        child: FilledButton(
          style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(50)),
          onPressed: _busy ? null : (_sent ? _verify : _send),
          child: _busy ? const _Spinner() : Text(_sent ? 'Log in' : 'Send code'),
        ),
      ),
      if (_sent)
        TextButton(
          onPressed: _busy ? null : () => setState(() {
            _sent = false;
            _code.clear();
            _error = null;
          }),
          child: const Text('Use a different email'),
        ),
    ]);
  }
}

class _Spinner extends StatelessWidget {
  const _Spinner();
  @override
  Widget build(BuildContext context) =>
      const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2));
}
