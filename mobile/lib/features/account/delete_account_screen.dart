import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../auth/session_provider.dart';
import '../../shared/chrome.dart';

/// The word a person must type to confirm. Compared ignoring case and surrounding spaces.
const deleteConfirmWord = 'DELETE';

bool canConfirmDeletion({required String typedWord, required String password}) =>
    typedWord.trim().toUpperCase() == deleteConfirmWord && password.isNotEmpty;

class DeleteAccountScreen extends ConsumerStatefulWidget {
  const DeleteAccountScreen({super.key});
  @override
  ConsumerState<DeleteAccountScreen> createState() => _DeleteAccountScreenState();
}

class _DeleteAccountScreenState extends ConsumerState<DeleteAccountScreen> {
  final _word = TextEditingController();
  final _password = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _word.dispose();
    _password.dispose();
    super.dispose();
  }

  bool get _ready => canConfirmDeletion(typedWord: _word.text, password: _password.text);

  Future<void> _delete() async {
    if (_busy || !_ready) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      // On success the session clears and the router moves to the login screen.
      await ref.read(sessionProvider.notifier).deleteAccount(_password.text);
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Delete account')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        const Text('What happens', style: TextStyle(fontWeight: FontWeight.w700)),
        const SizedBox(height: 8),
        const Text('• Your name, email, phone number and registration location are removed.\n'
            '• You are signed out everywhere and can never sign in to this account again.\n'
            '• Bills, payments and ledger entries for your flat stay in your society\'s books, '
            'because they are accounting records. They no longer show your name.\n'
            '• Notices, discussion posts and complaints you wrote stay visible to your society.\n'
            '• This cannot be undone.'),
        const SizedBox(height: 20),
        TextField(
          controller: _password,
          obscureText: true,
          onChanged: (_) => setState(() {}),
          decoration: const InputDecoration(labelText: 'Your password'),
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _word,
          autocorrect: false,
          onChanged: (_) => setState(() {}),
          decoration: const InputDecoration(labelText: 'Type $deleteConfirmWord to confirm'),
        ),
        const SizedBox(height: 16),
        if (_error != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ),
        FilledButton(
          style: FilledButton.styleFrom(backgroundColor: const Color(0xFFDC2626)),
          onPressed: (_busy || !_ready) ? null : _delete,
          child: _busy
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Text('Delete my account'),
        ),
      ]),
    );
  }
}
