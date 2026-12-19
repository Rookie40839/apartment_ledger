import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/theme.dart';
import '../../auth/session_provider.dart';
import 'flats_screen.dart';
import '../../../shared/chrome.dart';

/// DS3: the admin Residents tab. Flats and residents are admin-only on the server
/// (`/admin/flats` allows SUPER_ADMIN and ADMIN), so accountants and auditors see a short
/// explanation instead of a screen that would only fail.
class ResidentsTab extends ConsumerWidget {
  const ResidentsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = ref.watch(sessionProvider).valueOrNull?.role;
    if (role?.canManageCommunity ?? false) return const FlatsScreen();
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('Flats and residents')),
      body: const Center(
        child: Padding(
          padding: EdgeInsets.all(32),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Icon(Icons.lock_outline, size: 40, color: AppColors.textMuted),
            SizedBox(height: 12),
            Text(
              'Only society admins can manage flats and residents.',
              textAlign: TextAlign.center,
              style: TextStyle(color: AppColors.textMuted),
            ),
          ]),
        ),
      ),
    );
  }
}
