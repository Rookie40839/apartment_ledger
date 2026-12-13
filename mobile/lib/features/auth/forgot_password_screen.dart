import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import 'auth_widgets.dart';
import 'session_provider.dart';

class ForgotPasswordScreen extends ConsumerStatefulWidget {
  const ForgotPasswordScreen({super.key});
  @override
  ConsumerState<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends ConsumerState<ForgotPasswordScreen> {
  final _email = TextEditingController();
  final _code = TextEditingController();
  final _password = TextEditingController();
  bool _busy = false;
  bool _sent = false;
  String? _error;

  @override
  void dispose() {
    _email.dispose();
    _code.dispose();
    _password.dispose();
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

  Future<void> _send() => _run(() async {
        if (_email.text.trim().isEmpty) throw const ApiError('Enter your email.');
        await ref.read(sessionProvider.notifier).sendOtp(_email.text, purpose: 'RESET_PASSWORD');
        if (mounted) setState(() => _sent = true);
      });

  Future<void> _reset() => _run(() async {
        if (_code.text.trim().isEmpty) throw const ApiError('Enter the code from your email.');
        if (_password.text.length < 8) throw const ApiError('Password must be at least 8 characters.');
        await ref.read(sessionProvider.notifier).resetPassword(_email.text, _code.text, _password.text);
        if (!mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Password changed. Please sign in.')),
        );
        context.go('/login');
      });

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(leading: BackButton(onPressed: () => context.go('/login'))),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 420),
              child: Column(children: [
                const AuthHeader(subtitle: 'Reset your password'),
                const SizedBox(height: 24),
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
                  ),
                  const SizedBox(height: 12),
                  TextField(
                    controller: _password,
                    obscureText: true,
                    decoration: const InputDecoration(labelText: 'New password (8+ characters)'),
                  ),
                ],
                const SizedBox(height: 12),
                ErrorText(_error),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: _busy ? null : (_sent ? _reset : _send),
                    child: Text(_sent ? 'Change password' : 'Send code'),
                  ),
                ),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}
