import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../auth/session_provider.dart';
import '../../core/theme.dart';
import '../../shared/chrome.dart';
import '../../shared/eyebrow_label.dart';
import '../../shared/page_header.dart';

/// Matches the server's ChangePasswordRequest (@Size(min = 8)).
const minPasswordLength = 8;

/// Checks the form before it is sent. Returns the message to show, or null when it can go.
String? changePasswordError({required String current, required String next, required String confirm}) {
  if (current.isEmpty) return 'Enter your current password.';
  if (next.length < minPasswordLength) return 'The new password must be at least $minPasswordLength characters.';
  if (next != confirm) return 'The new passwords do not match.';
  if (next == current) return 'The new password must be different from the current one.';
  return null;
}

/// For residents and staff alike. On success this phone stays signed in and every other device is signed out.
class ChangePasswordScreen extends ConsumerStatefulWidget {
  const ChangePasswordScreen({super.key, this.embedded = false});

  /// SYS-03: the form as a card on the Profile page; it clears itself after saving.
  final bool embedded;
  @override
  ConsumerState<ChangePasswordScreen> createState() => _ChangePasswordScreenState();
}

class _ChangePasswordScreenState extends ConsumerState<ChangePasswordScreen> {
  final _current = TextEditingController();
  final _next = TextEditingController();
  final _confirm = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _current.dispose();
    _next.dispose();
    _confirm.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_busy) return;
    final error = changePasswordError(current: _current.text, next: _next.text, confirm: _confirm.text);
    if (error != null) {
      setState(() => _error = error);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(sessionProvider.notifier).changePassword(_current.text, _next.text);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Password changed. Your other devices have been signed out.')));
      if (widget.embedded) {
        _current.clear();
        _next.clear();
        _confirm.clear();
      } else {
        Navigator.of(context).maybePop();
      }
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    const rule = TextStyle(fontSize: 12, color: AppColors.textMuted, height: 1.5);
    final form = AutofillGroup(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        const EyebrowLabel('Change password'),
        const SizedBox(height: 8),
        const FieldLabel('Current password'),
        TextField(controller: _current, obscureText: true, autofillHints: const [AutofillHints.password]),
        const SizedBox(height: 12),
        const FieldLabel('New password'),
        TextField(controller: _next, obscureText: true, autofillHints: const [AutofillHints.newPassword]),
        const SizedBox(height: 6),
        const Text('• At least $minPasswordLength characters\n• Different from the current one', style: rule),
        const SizedBox(height: 12),
        const FieldLabel('Confirm new password'),
        TextField(controller: _confirm, obscureText: true, autofillHints: const [AutofillHints.newPassword]),
        const SizedBox(height: 8),
        const Text('Other phones and browsers signed in to this account will be signed out.', style: rule),
        const SizedBox(height: 14),
        if (_error != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ),
        OutlinedButton(
          style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(48)),
          onPressed: _busy ? null : _save,
          child: _busy
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Text('Update password'),
        ),
      ]),
    );
    if (widget.embedded) return AppCard(child: form);
    return Scaffold(
      appBar: SubPageAppBar(),
      body: ListView(padding: const EdgeInsets.all(16), children: [AppCard(child: form)]),
    );
  }
}
