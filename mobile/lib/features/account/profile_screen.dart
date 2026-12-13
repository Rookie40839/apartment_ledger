import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../shared/async_body.dart';
import '../auth/session_provider.dart';
import 'profile_repository.dart';

/// Profile (Canva SYS-03): who is signed in, plus Change password, Sign out and Delete account.
/// [home] is the area it was opened from ("/resident" or "/admin"); the account screens live under it.
class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({super.key, required this.home});

  final String home;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Profile')),
      body: AsyncBody<Profile>(
        value: ref.watch(profileProvider),
        onRetry: () => ref.invalidate(profileProvider),
        data: (p) => ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Center(
              child: CircleAvatar(
                radius: 36,
                child: Text(p.initials, style: theme.textTheme.titleLarge),
              ),
            ),
            const SizedBox(height: 12),
            Text(p.fullName, style: theme.textTheme.titleLarge, textAlign: TextAlign.center),
            if (p.societyName != null)
              Text(p.societyName!, style: theme.textTheme.bodyMedium, textAlign: TextAlign.center),
            const SizedBox(height: 16),
            Card(
              child: Column(children: [
                _Row(Icons.badge_outlined, 'Role', p.roleLabel),
                _Row(Icons.email_outlined, 'Email', p.email),
                if (p.mobile != null) _Row(Icons.phone_outlined, 'Phone', p.mobile!),
                if (p.flatLabel != null) _Row(Icons.home_outlined, 'Flat', p.flatLabel!),
                if (p.aptCode != null) _Row(Icons.tag, 'Apt code', p.aptCode!),
              ]),
            ),
            const SizedBox(height: 16),
            Card(
              child: Column(children: [
                ListTile(
                  leading: const Icon(Icons.lock_outline),
                  title: const Text('Change password'),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => context.go('$home/change-password'),
                ),
                ListTile(
                  leading: const Icon(Icons.logout),
                  title: const Text('Sign out'),
                  onTap: () => ref.read(sessionProvider.notifier).logout(),
                ),
                ListTile(
                  leading: Icon(Icons.delete_outline, color: theme.colorScheme.error),
                  title: Text('Delete account', style: TextStyle(color: theme.colorScheme.error)),
                  onTap: () => context.go('$home/delete-account'),
                ),
              ]),
            ),
          ],
        ),
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.icon, this.label, this.value);
  final IconData icon;
  final String label;
  final String value;

  @override
  Widget build(BuildContext context) => ListTile(
        leading: Icon(icon),
        title: Text(label, style: Theme.of(context).textTheme.bodySmall),
        subtitle: SelectableText(value, style: Theme.of(context).textTheme.bodyLarge),
      );
}

/// The avatar in the home app bars; opens the Profile screen.
class ProfileButton extends StatelessWidget {
  const ProfileButton({super.key, required this.home});
  final String home;

  @override
  Widget build(BuildContext context) => IconButton(
        tooltip: 'Profile',
        icon: const CircleAvatar(radius: 14, child: Icon(Icons.person, size: 18)),
        onPressed: () => context.go('$home/profile'),
      );
}
