import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../core/role.dart';
import '../core/theme.dart';
import '../features/account/profile_repository.dart';
import '../features/auth/session_provider.dart';
import '../features/notifications/notification_bell.dart' show badgeText;
import '../features/notifications/notifications_repository.dart';

/// The text in the role pill: the resident's apt code, or the staff role ("ADMIN", "SUPER ADMIN").
/// A resident whose code has not loaded yet shows "RESIDENT".
String rolePillText(AppRole? role, String? aptCode) {
  if (role == null) return '';
  if (role == AppRole.resident) return (aptCode == null || aptCode.isEmpty) ? 'RESIDENT' : aptCode;
  return switch (role) {
    AppRole.superAdmin => 'SUPER ADMIN',
    AppRole.admin => 'ADMIN',
    AppRole.accountant => 'ACCOUNTANT',
    AppRole.auditor => 'AUDITOR',
    AppRole.resident => 'RESIDENT',
  };
}

/// The Canva top bar, drawn from plain values (the shells use [AppTopBar], which reads them).
class AppTopBarView extends StatelessWidget implements PreferredSizeWidget {
  const AppTopBarView({
    super.key,
    this.title = 'ApartmentLedger',
    required this.rolePill,
    required this.unread,
    required this.initials,
    this.onBell,
    this.onAvatar,
  });

  final String title;
  final String rolePill;
  final int unread;
  final String initials;
  final VoidCallback? onBell;
  final VoidCallback? onAvatar;

  @override
  Size get preferredSize => const Size.fromHeight(AppSizes.topBarHeight);

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.page,
      child: SafeArea(
        bottom: false,
        child: SizedBox(
          height: AppSizes.topBarHeight,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Row(children: [
              Container(
                width: 36,
                height: 36,
                alignment: Alignment.center,
                decoration: BoxDecoration(color: AppColors.forest, borderRadius: BorderRadius.circular(10)),
                child: const Text('AL',
                    style: TextStyle(fontFamily: AppFonts.mono, color: Colors.white, fontWeight: FontWeight.w500, fontSize: 13)),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700, color: AppColors.text)),
              ),
              if (rolePill.isNotEmpty)
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                  decoration: BoxDecoration(color: AppColors.ink, borderRadius: BorderRadius.circular(AppRadii.pill)),
                  child: Text(rolePill,
                      style: const TextStyle(
                          fontFamily: AppFonts.mono, color: AppColors.warning, fontSize: 11, letterSpacing: 1, fontWeight: FontWeight.w500)),
                ),
              const SizedBox(width: 6),
              IconButton(
                tooltip: 'Notifications',
                onPressed: onBell,
                style: IconButton.styleFrom(backgroundColor: AppColors.surface, side: const BorderSide(color: AppColors.border)),
                icon: Badge(
                  isLabelVisible: unread > 0,
                  label: Text(badgeText(unread)),
                  backgroundColor: AppColors.danger,
                  child: const Icon(Icons.notifications_outlined, color: AppColors.text),
                ),
              ),
              const SizedBox(width: 2),
              Tooltip(
                message: 'Profile',
                child: InkWell(
                  customBorder: const CircleBorder(),
                  onTap: onAvatar,
                  child: CircleAvatar(
                    radius: 18,
                    backgroundColor: AppColors.actionSoft,
                    child: initials.isEmpty
                        ? const Icon(Icons.person, size: 20, color: AppColors.forest)
                        : Text(initials,
                            style: const TextStyle(color: AppColors.forest, fontWeight: FontWeight.w700, fontSize: 13)),
                  ),
                ),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}

/// The top bar for a shell: role pill, unread count and initials come from the session,
/// GET /auth/me and the notifications count. [home] is "/resident" or "/admin".
class AppTopBar extends ConsumerWidget implements PreferredSizeWidget {
  const AppTopBar({super.key, required this.home});
  final String home;

  @override
  Size get preferredSize => const Size.fromHeight(AppSizes.topBarHeight);

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = ref.watch(sessionProvider).valueOrNull?.role;
    final profile = ref.watch(profileProvider).valueOrNull; // the bar never shows an error
    final unread = ref.watch(unreadCountProvider).valueOrNull ?? 0;
    return AppTopBarView(
      rolePill: rolePillText(role, profile?.aptCode),
      unread: unread,
      initials: profile?.initials ?? '',
      // DS3: residents have an Alerts tab; staff open notifications over Home.
      onBell: home == '/resident'
          ? () => context.go('/resident/alerts')
          : () async {
              await context.push<void>('$home/notifications');
              if (context.mounted) ref.invalidate(unreadCountProvider);
            },
      onAvatar: () => context.go('$home/profile'),
    );
  }
}
