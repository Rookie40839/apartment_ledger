import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';

/// FT5/FT6: shown when sign-in is refused because the account waits for approval or was rejected.
class AccountStatusScreen extends StatelessWidget {
  const AccountStatusScreen({super.key, required this.code});

  final String? code;

  bool get _rejected => code == ApiError.accountRejected;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final title = _rejected ? 'Registration rejected' : 'Waiting for approval';
    final body = _rejected
        ? 'Your registration was not approved. The reason was emailed to you. '
            'If you think this is a mistake, contact your society office.'
        : 'Your account is waiting for approval because the location check did not pass. '
            'We will email you when it is approved; you can sign in after that.';
    return Scaffold(
      appBar: AppBar(title: Text(title)),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: Padding(
              padding: const EdgeInsets.all(24),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                Icon(_rejected ? Icons.block : Icons.hourglass_top, size: 56,
                    color: _rejected ? theme.colorScheme.error : theme.colorScheme.primary),
                const SizedBox(height: 16),
                Text(title, style: theme.textTheme.titleLarge, textAlign: TextAlign.center),
                const SizedBox(height: 12),
                Text(body, textAlign: TextAlign.center),
                const SizedBox(height: 24),
                FilledButton(onPressed: () => context.go('/login'), child: const Text('Back to login')),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

/// Where a refused sign-in should go: the status screen for an approval code, else null.
String? accountStatusLocation(ApiError e) => e.isAccountStatus
    ? Uri(path: '/account-status', queryParameters: {'code': e.code!}).toString()
    : null;
