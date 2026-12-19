import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../auth/session_provider.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../shared/ad_strip.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';

/// Everything that does not fit in the bottom bar. Entries appear only for roles that can use them.
class MoreScreen extends ConsumerWidget {
  const MoreScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = ref.watch(sessionProvider).valueOrNull?.role;
    return Scaffold(
      body: ListView(padding: const EdgeInsets.fromLTRB(16, 8, 16, 24), children: staggered([
        const PageHeader(eyebrow: 'Admin', title: 'All tools', subtitle: 'Everything that does not fit in the bottom bar.'),
        const AdStrip(placement: AdPlacement.top, screen: 'MORE'),
        const SizedBox(height: 12),
        NavCard(
          icon: LucideIcons.wallet,
          title: 'Expenses',
          subtitle: 'Spending and recurring costs',
          onTap: () => context.go('/admin/more/expenses'),
        ),
        NavCard(
          icon: LucideIcons.users,
          title: 'Community',
          subtitle: 'Notices, meetings, discussions',
          onTap: () => context.go('/admin/more/community'),
        ),
        if (role?.canApproveRegistrations ?? false)
          NavCard(
            icon: LucideIcons.userCheck,
            title: 'Approvals',
            subtitle: 'Registrations waiting for approval',
            onTap: () => context.go('/admin/more/approvals'),
          ),
        if (role?.canManageCommunity ?? false) ...[
          NavCard(
            icon: LucideIcons.building2,
            title: 'Flats and residents',
            onTap: () => context.go('/admin/residents'),
          ),
          NavCard(
            icon: LucideIcons.userPlus,
            title: 'Invites',
            onTap: () => context.go('/admin/more/invites'),
          ),
          NavCard(
            icon: LucideIcons.folder,
            title: 'Documents',
            onTap: () => context.go('/admin/more/documents'),
          ),
        ],
        // Every staff role may read these; only the settings screen has write actions, gated inside it.
        NavCard(
          icon: LucideIcons.slidersHorizontal,
          title: 'Billing settings',
          subtitle: (role?.canEditBillingSettings ?? false) ? 'Maintenance, due day, late fee' : 'View only',
          onTap: () => context.go('/admin/more/settings'),
        ),
        NavCard(
          icon: LucideIcons.qrCode,
          title: 'Payment details',
          subtitle: (role?.canEditPaymentDetails ?? false) ? 'UPI ID, bank account and QR residents pay' : 'View only',
          onTap: () => context.go('/admin/more/payment-details'),
        ),
        NavCard(
          icon: LucideIcons.history,
          title: 'Audit log',
          subtitle: 'Who changed what, and when',
          onTap: () => context.go('/admin/more/audit'),
        ),
        const SizedBox(height: 8),
        // Change password, Sign out and Delete account live on the Profile screen (FT6).
        NavCard(
          icon: LucideIcons.circleUser,
          title: 'Profile',
          subtitle: 'Password, sign out, delete account',
          onTap: () => context.go('/admin/profile'),
        ),
        const SizedBox(height: 12),
        const AdStrip(placement: AdPlacement.bottom, screen: 'MORE'),
      ])),
    );
  }
}
