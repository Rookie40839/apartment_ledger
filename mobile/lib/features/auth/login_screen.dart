import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../core/theme.dart';
import 'account_status_screen.dart';
import 'auth_widgets.dart';
import 'session_provider.dart';

class LoginScreen extends StatelessWidget {
  const LoginScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return DefaultTabController(
      length: 2,
      child: Scaffold(
        body: SafeArea(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(24),
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 420),
                child: Column(children: [
                  const AuthHeader(subtitle: 'Sign in to your society'),
                  const SizedBox(height: 24),
                  const TabBar(tabs: [Tab(text: 'Password'), Tab(text: 'Email code')]),
                  const SizedBox(height: 16),
                  // Both tabs keep their own state; a fixed height avoids a TabBarView in a scroll view.
                  SizedBox(
                    height: 320,
                    child: const TabBarView(children: [_PasswordTab(), _CodeTab()]),
                  ),
                  const Divider(height: 32),
                  const Text('New here?', style: TextStyle(color: AppColors.neutral500)),
                  const SizedBox(height: 8),
                  SizedBox(
                    width: double.infinity,
                    child: OutlinedButton.icon(
                      onPressed: () => context.go('/register/invite'),
                      icon: const Icon(Icons.vpn_key_outlined),
                      label: const Text('Join with an invite code'),
                    ),
                  ),
                  const SizedBox(height: 8),
                  SizedBox(
                    width: double.infinity,
                    child: TextButton.icon(
                      onPressed: () => context.go('/register/society'),
                      icon: const Icon(Icons.add_business_outlined),
                      label: const Text('Register a new society'),
                    ),
                  ),
                ]),
              ),
            ),
          ),
        ),
      ),
    );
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
    return Column(children: [
      TextField(
        controller: _email,
        keyboardType: TextInputType.emailAddress,
        autofillHints: const [AutofillHints.email],
        decoration: const InputDecoration(labelText: 'Email'),
      ),
      const SizedBox(height: 12),
      TextField(
        controller: _password,
        obscureText: true,
        autofillHints: const [AutofillHints.password],
        decoration: const InputDecoration(labelText: 'Password'),
        onSubmitted: (_) => _submit(),
      ),
      const SizedBox(height: 12),
      ErrorText(_error),
      SizedBox(
        width: double.infinity,
        child: FilledButton(
          onPressed: _busy ? null : _submit,
          child: _busy ? const _Spinner() : const Text('Sign in'),
        ),
      ),
      TextButton(onPressed: () => context.go('/forgot'), child: const Text('Forgot password?')),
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
    return Column(children: [
      TextField(
        controller: _email,
        enabled: !_sent,
        keyboardType: TextInputType.emailAddress,
        decoration: const InputDecoration(labelText: 'Email'),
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
          onPressed: _busy ? null : (_sent ? _verify : _send),
          child: _busy ? const _Spinner() : Text(_sent ? 'Sign in' : 'Send code'),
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
