import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../auth/session_provider.dart';
import '../../shared/chrome.dart';

/// Everything that does not fit in the bottom bar. Entries appear only for roles that can use them.
class MoreScreen extends ConsumerWidget {
  const MoreScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = ref.watch(sessionProvider).valueOrNull?.role;
    return Scaffold(
      appBar: SubPageAppBar(title: const Text('More')),
      body: ListView(children: [
        ListTile(
          leading: const Icon(Icons.shopping_bag_outlined),
          title: const Text('Expenses'),
          subtitle: const Text('Spending and recurring costs'),
          onTap: () => context.go('/admin/more/expenses'),
        ),
        ListTile(
          leading: const Icon(Icons.groups_outlined),
          title: const Text('Community'),
          subtitle: const Text('Notices, meetings, discussions'),
          onTap: () => context.go('/admin/more/community'),
        ),
        if (role?.canApproveRegistrations ?? false)
          ListTile(
            leading: const Icon(Icons.how_to_reg_outlined),
            title: const Text('Approvals'),
            subtitle: const Text('Registrations waiting for approval'),
            onTap: () => context.go('/admin/more/approvals'),
          ),
        if (role?.canManageCommunity ?? false) ...[
          ListTile(
            leading: const Icon(Icons.apartment),
            title: const Text('Flats and residents'),
            onTap: () => context.go('/admin/residents'),
          ),
          ListTile(
            leading: const Icon(Icons.person_add_alt),
            title: const Text('Invites'),
            onTap: () => context.go('/admin/more/invites'),
          ),
          ListTile(
            leading: const Icon(Icons.folder_outlined),
            title: const Text('Documents'),
            onTap: () => context.go('/admin/more/documents'),
          ),
        ],
        // Every staff role may read these; only the settings screen has write actions, gated inside it.
        ListTile(
          leading: const Icon(Icons.tune),
          title: const Text('Billing settings'),
          subtitle: Text((role?.canEditBillingSettings ?? false) ? 'Maintenance, due day, late fee' : 'View only'),
          onTap: () => context.go('/admin/more/settings'),
        ),
        ListTile(
          leading: const Icon(Icons.qr_code_2),
          title: const Text('Payment details'),
          subtitle: Text((role?.canEditPaymentDetails ?? false) ? 'UPI ID, bank account and QR residents pay' : 'View only'),
          onTap: () => context.go('/admin/more/payment-details'),
        ),
        ListTile(
          leading: const Icon(Icons.history),
          title: const Text('Audit log'),
          subtitle: const Text('Who changed what, and when'),
          onTap: () => context.go('/admin/more/audit'),
        ),
        const Divider(),
        // Change password, Sign out and Delete account live on the Profile screen (FT6).
        ListTile(
          leading: const Icon(Icons.account_circle_outlined),
          title: const Text('Profile'),
          subtitle: const Text('Password, sign out, delete account'),
          onTap: () => context.go('/admin/profile'),
        ),
      ]),
    );
  }
}
