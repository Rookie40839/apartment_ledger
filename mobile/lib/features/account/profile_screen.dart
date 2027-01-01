import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/async_body.dart';
import '../../shared/eyebrow_label.dart';
import '../../shared/legal_links.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';
import '../auth/session_provider.dart';
import 'change_password_screen.dart';
import 'profile_repository.dart';

/// Profile (Canva SYS-03): who is signed in, the change-password form, Log out and Delete account.
/// [home] is the area it was opened from ("/resident" or "/admin"); the account screens live under it.
class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({super.key, required this.home});

  final String home;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      body: AsyncBody<Profile>(
        value: ref.watch(profileProvider),
        onRetry: () => ref.invalidate(profileProvider),
        data: (p) => ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: staggered([
            const PageHeader(
              eyebrow: 'Account',
              title: 'Profile',
              subtitle: 'Your details, apartment code and account settings.',
            ),
            const AdStrip(placement: AdPlacement.top, screen: 'PROFILE'),
            const SizedBox(height: 12),
            AppCard(
              child: Row(children: [
                Container(
                  width: 56,
                  height: 56,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(color: AppColors.actionSoft, borderRadius: BorderRadius.circular(16)),
                  child: Text(p.initials,
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700, color: AppColors.forest)),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(p.fullName,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700, color: AppColors.text)),
                    const SizedBox(height: 2),
                    Text([p.roleLabel, if (p.societyName != null) p.societyName!].join(' · '),
                        style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
                    if (p.aptCode != null) ...[
                      const SizedBox(height: 6),
                      AptCodeTag(p.aptCode!),
                    ],
                  ]),
                ),
              ]),
            ),
            const SizedBox(height: 12),
            AppCard(
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                const EyebrowLabel('Personal details'),
                const SizedBox(height: 8),
                _Field('Full name', p.fullName),
                _Field('Email', p.email, note: 'To change your email, contact the admin.'),
                if (p.mobile != null) _Field('Mobile', p.mobile!),
                if (p.flatLabel != null) _Field('Flat', p.flatLabel!),
              ]),
            ),
            const SizedBox(height: 12),
            const ChangePasswordScreen(embedded: true),
            const SizedBox(height: 14),
            PressScale(
              child: TextButton.icon(
                style: TextButton.styleFrom(
                  backgroundColor: AppColors.dangerSoft,
                  foregroundColor: AppColors.danger,
                  minimumSize: const Size.fromHeight(50),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                ),
                onPressed: () => ref.read(sessionProvider.notifier).logout(),
                icon: const Icon(LucideIcons.logOut, size: 18),
                label: const Text('Log out', style: TextStyle(fontWeight: FontWeight.w700)),
              ),
            ),
            const SizedBox(height: 6),
            TextButton(
              onPressed: () => context.go('$home/delete-account'),
              child: const Text('Delete account', style: TextStyle(color: AppColors.textMuted)),
            ),
            const LegalLinks(),
            const SizedBox(height: 8),
            const AdStrip(placement: AdPlacement.bottom, screen: 'PROFILE'),
          ]),
        ),
      ),
    );
  }
}

class _Field extends StatelessWidget {
  const _Field(this.label, this.value, {this.note});
  final String label;
  final String value;
  final String? note;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          FieldLabel(label),
          InputDecorator(
            decoration: const InputDecoration(filled: true, fillColor: Color(0xFFF3F6F4)),
            child: SelectableText(value, style: const TextStyle(fontSize: 15)),
          ),
          if (note != null) ...[
            const SizedBox(height: 4),
            Text(note!, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
          ],
        ]),
      );
}
