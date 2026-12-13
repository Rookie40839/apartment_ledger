import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import 'account_status_screen.dart';
import '../../shared/page_header.dart';
import '../../shared/segmented_tabs.dart';
import 'auth_widgets.dart';
import 'session_provider.dart';

enum _Mode { login, register }

/// DS3 (AUTH-01): dark welcome header, then Log in / Register. Log in keeps both ways in:
/// password, or a code sent by email. Register lists the three ways to join.
class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key});

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  _Mode _mode = _Mode.login;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(20),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 440),
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                const AuthHeader(subtitle: 'Society accounts, dues and community, in one ledger.'),
                const SizedBox(height: 18),
                SegmentedTabs<_Mode>(
                  segments: const [(_Mode.login, 'Log in'), (_Mode.register, 'Register')],
                  selected: _mode,
                  onChanged: (m) => setState(() => _mode = m),
                ),
                const SizedBox(height: 18),
                if (_mode == _Mode.login) const _LoginPanel() else const _RegisterPanel(),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

class _LoginPanel extends StatelessWidget {
  const _LoginPanel();

  @override
  Widget build(BuildContext context) {
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const PageHeader(
        title: 'Welcome back',
        subtitle: "Log in to see your flat's dues, ledger and society updates.",
      ),
      DefaultTabController(
        length: 2,
        child: Card(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
            child: Column(children: const [
              TabBar(tabs: [Tab(text: 'Password'), Tab(text: 'Email code')]),
              SizedBox(height: 16),
              // Both tabs keep their own state; a fixed height avoids a TabBarView in a scroll view.
              SizedBox(height: 300, child: TabBarView(children: [_PasswordTab(), _CodeTab()])),
            ]),
          ),
        ),
      ),
    ]);
  }
}

class _RegisterPanel extends StatelessWidget {
  const _RegisterPanel();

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
      Align(
        alignment: Alignment.centerRight,
        child: TextButton(onPressed: () => context.go('/forgot'), child: const Text('Forgot password?')),
      ),
      ErrorText(_error),
      SizedBox(
        width: double.infinity,
        child: FilledButton(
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
