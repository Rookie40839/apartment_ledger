import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../core/role.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../core/theme.dart';
import 'chrome.dart';
import 'motion.dart';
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
/// [title] changes with a short slide when the page title scrolls under the bar, [onBack]
/// swaps the logo for a back button, and [progress] (0..1) draws the green scroll line.
class AppTopBarView extends StatelessWidget implements PreferredSizeWidget {
  const AppTopBarView({
    super.key,
    this.title = 'ApartmentLedger',
    required this.rolePill,
    required this.unread,
    required this.initials,
    this.onBell,
    this.onAvatar,
    this.onBack,
    this.progress = 0,
  });

  final String title;
  final String rolePill;
  final int unread;
  final String initials;
  final VoidCallback? onBell;
  final VoidCallback? onAvatar;
  final VoidCallback? onBack;
  final double progress;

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
          child: Stack(children: [
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Row(children: [
                AnimatedSwitcher(
                  duration: Motion.fast,
                  transitionBuilder: (c, a) => ScaleTransition(scale: a, child: FadeTransition(opacity: a, child: c)),
                  child: onBack == null
                      ? const LogoTile(key: ValueKey('logo'))
                      : _BackButton(key: const ValueKey('back'), onTap: onBack!),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: ClipRect(
                    child: AnimatedSwitcher(
                      duration: Motion.medium,
                      switchInCurve: Motion.curve,
                      switchOutCurve: Curves.easeIn,
                      layoutBuilder: (current, previous) =>
                          Stack(alignment: Alignment.centerLeft, children: [...previous, if (current != null) current]),
                      transitionBuilder: (c, a) => FadeTransition(
                        opacity: a,
                        child: SlideTransition(
                          position: Tween<Offset>(begin: const Offset(0, 0.6), end: Offset.zero).animate(a),
                          child: c,
                        ),
                      ),
                      child: Text(title,
                          key: ValueKey(title),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                              fontSize: 18, fontWeight: FontWeight.w700, color: AppColors.text, letterSpacing: -0.2)),
                    ),
                  ),
                ),
                if (rolePill.isNotEmpty) RolePill(rolePill),
                const SizedBox(width: 8),
                _BellButton(unread: unread, onTap: onBell),
                const SizedBox(width: 8),
                Tooltip(
                  message: 'Profile',
                  child: InkWell(
                    customBorder: const CircleBorder(),
                    onTap: onAvatar,
                    child: CircleAvatar(
                      radius: 18,
                      backgroundColor: AppColors.actionSoft,
                      child: initials.isEmpty
                          ? const Icon(LucideIcons.userRound, size: 18, color: AppColors.forest)
                          : Text(initials,
                              style:
                                  const TextStyle(color: AppColors.forest, fontWeight: FontWeight.w700, fontSize: 13)),
                    ),
                  ),
                ),
              ]),
            ),
            // The scroll line: a faint track with the green share scrolled so far.
            Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              height: 2.5,
              child: AnimatedOpacity(
                opacity: progress > 0.01 ? 1 : 0,
                duration: Motion.fast,
                child: Align(
                  alignment: Alignment.centerLeft,
                  child: FractionallySizedBox(
                    widthFactor: progress.clamp(0.0, 1.0),
                    child: const ColoredBox(color: AppColors.action),
                  ),
                ),
              ),
            ),
          ]),
        ),
      ),
    );
  }
}

/// The dark-green "AL" tile at the left of the bar and on the welcome screens.
class LogoTile extends StatelessWidget {
  const LogoTile({super.key, this.size = 36});
  final double size;

  @override
  Widget build(BuildContext context) => Container(
        width: size,
        height: size,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          gradient: const LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [AppColors.forest, AppColors.forestDark],
          ),
          borderRadius: BorderRadius.circular(size * 0.3),
          boxShadow: const [BoxShadow(color: Color(0x2A10241D), blurRadius: 6, offset: Offset(0, 2))],
        ),
        child: Text('AL',
            style: TextStyle(
                fontFamily: AppFonts.sans, color: Colors.white, fontWeight: FontWeight.w700, fontSize: size * 0.36)),
      );
}

/// The dark pill with the apt code or staff role, in gold monospace.
class RolePill extends StatelessWidget {
  const RolePill(this.text, {super.key});
  final String text;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
        decoration: BoxDecoration(color: AppColors.ink, borderRadius: BorderRadius.circular(AppRadii.pill)),
        child: Text(text,
            style: const TextStyle(
                fontFamily: AppFonts.mono,
                color: AppColors.warning,
                fontSize: 11,
                letterSpacing: 0.6,
                fontWeight: FontWeight.w500)),
      );
}

class _BackButton extends StatelessWidget {
  const _BackButton({super.key, required this.onTap});
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Tooltip(
        message: 'Back',
        child: Material(
          color: AppColors.surface,
          shape: const CircleBorder(side: BorderSide(color: AppColors.border)),
          child: InkWell(
            customBorder: const CircleBorder(),
            onTap: onTap,
            child: const SizedBox(
                width: 36, height: 36, child: Icon(LucideIcons.chevronLeft, size: 20, color: AppColors.text)),
          ),
        ),
      );
}

class _BellButton extends StatelessWidget {
  const _BellButton({required this.unread, this.onTap});
  final int unread;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => Tooltip(
        message: 'Notifications',
        child: PressScale(
          child: Stack(clipBehavior: Clip.none, children: [
            Material(
              color: AppColors.surface,
              shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(12),
                side: const BorderSide(color: AppColors.border),
              ),
              child: InkWell(
                borderRadius: BorderRadius.circular(12),
                onTap: onTap,
                child: const SizedBox(
                  width: 38,
                  height: 38,
                  child: Icon(LucideIcons.bell, size: 19, color: AppColors.text),
                ),
              ),
            ),
            if (unread > 0)
              Positioned(
                right: -5,
                top: -5,
                child: IgnorePointer(
                  child: Container(
                    constraints: const BoxConstraints(minWidth: 18),
                    height: 18,
                    padding: const EdgeInsets.symmetric(horizontal: 4),
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: AppColors.danger,
                      borderRadius: BorderRadius.circular(9),
                      border: Border.all(color: AppColors.page, width: 1.5),
                    ),
                    child: Text(badgeText(unread),
                        style: const TextStyle(color: Colors.white, fontSize: 9.5, fontWeight: FontWeight.w700, height: 1)),
                  ),
                ),
              ),
          ]),
        ),
      );
}

/// The top bar for a shell: role pill, unread count and initials come from the session,
/// GET /auth/me and the notifications count. [home] is "/resident" or "/admin".
class AppTopBar extends ConsumerWidget implements PreferredSizeWidget {
  const AppTopBar({super.key, required this.home, this.location = ''});
  final String home;

  /// The current route, so the back button appears and goes with the screen.
  final String location;

  @override
  Size get preferredSize => const Size.fromHeight(AppSizes.topBarHeight);

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = ref.watch(sessionProvider).valueOrNull?.role;
    final profile = ref.watch(profileProvider).valueOrNull; // the bar never shows an error
    final unread = ref.watch(unreadCountProvider).valueOrNull ?? 0;
    final chrome = Chrome.maybeOf(context);
    final router = GoRouter.of(context);
    return AppTopBarView(
      title: chrome?.title ?? 'ApartmentLedger',
      progress: chrome?.progress ?? 0,
      onBack: router.canPop() ? () => router.pop() : null,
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
