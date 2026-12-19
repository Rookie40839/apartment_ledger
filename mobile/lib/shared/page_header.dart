import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'chrome.dart';
import 'eyebrow_label.dart';
import 'motion.dart';

/// DS3: a screen's large title, as on the Canva frames: optional eyebrow, bold title, muted line.
class PageHeader extends StatelessWidget {
  const PageHeader({super.key, required this.title, this.subtitle, this.eyebrow, this.barTitle});

  final String title;
  final String? subtitle;
  final String? eyebrow;

  /// Shown in the top bar once this header scrolls away; defaults to [title].
  final String? barTitle;

  @override
  Widget build(BuildContext context) {
    return CollapsingTitleWatcher(
      title: barTitle ?? title,
      child: Entrance(child: _header()),
    );
  }

  Widget _header() {
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        if (eyebrow != null) ...[EyebrowLabel(eyebrow!), const SizedBox(height: 6)],
        Text(title,
            style: const TextStyle(
                fontSize: 30, fontWeight: FontWeight.w700, color: AppColors.text, height: 1.12, letterSpacing: -0.8)),
        if (subtitle != null) ...[
          const SizedBox(height: 6),
          Text(subtitle!, style: const TextStyle(fontSize: 14, color: AppColors.textMuted, height: 1.35)),
        ],
      ]),
    );
  }
}

/// DS3: a white row card with a tinted icon, title, sub-line and chevron
/// ("Register your society", notices on Home, document categories).
class NavCard extends StatelessWidget {
  const NavCard({
    super.key,
    required this.icon,
    required this.title,
    this.subtitle,
    this.onTap,
    this.dark = false,
    this.trailing,
  });

  final IconData icon;
  final String title;
  final String? subtitle;
  final VoidCallback? onTap;

  /// A dark icon tile, for the main choice in a list.
  final bool dark;

  /// Shown instead of the chevron.
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: PressScale(
        enabled: onTap != null,
        child: DecoratedBox(
          decoration: cardDecoration(),
          child: Material(
            color: Colors.transparent,
            borderRadius: BorderRadius.circular(AppRadii.card),
            clipBehavior: Clip.antiAlias,
            child: InkWell(
              onTap: onTap,
              child: Padding(
                padding: const EdgeInsets.all(14),
                child: Row(children: [
                  Container(
                    width: 42,
                    height: 42,
                    decoration: BoxDecoration(
                      color: dark ? AppColors.ink : AppColors.actionSoft,
                      borderRadius: BorderRadius.circular(AppRadii.button),
                    ),
                    child: Icon(icon, size: 21, color: dark ? Colors.white : AppColors.forest),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(title,
                          style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: AppColors.text)),
                      if (subtitle != null)
                        Text(subtitle!,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
                    ]),
                  ),
                  trailing ??
                      (onTap == null
                          ? const SizedBox.shrink()
                          : const Icon(LucideIcons.chevronRight, size: 18, color: AppColors.textMuted)),
                ]),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// A section title with an optional link on the right ("Latest notices · View all").
class SectionHeader extends StatelessWidget {
  const SectionHeader(this.title, {super.key, this.action, this.onAction, this.trailing});
  final String title;
  final String? action;
  final VoidCallback? onAction;

  /// Muted text on the right instead of a link ("4 files", "11 rows").
  final String? trailing;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 6, bottom: 10),
        child: Row(children: [
          Expanded(
            child:
                Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
          ),
          if (trailing != null) Text(trailing!, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
          if (action != null)
            InkWell(
              onTap: onAction,
              borderRadius: BorderRadius.circular(6),
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 2, vertical: 4),
                child: Text(action!,
                    style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: AppColors.action)),
              ),
            ),
        ]),
      );
}

/// How a status reads: colours for [StatusPill].
enum PillTone { green, amber, red, blue, grey, ink }

/// A small rounded status label with a dot ("• Open", "• Paid", "• Urgent").
class StatusPill extends StatelessWidget {
  const StatusPill(this.label, {super.key, this.tone = PillTone.grey, this.dot = true});
  final String label;
  final PillTone tone;
  final bool dot;

  static (Color, Color) colors(PillTone t) => switch (t) {
        PillTone.green => (const Color(0xFFE3F2EA), const Color(0xFF1B7A55)),
        PillTone.amber => (const Color(0xFFFFF1D9), const Color(0xFF9A6A10)),
        PillTone.red => (AppColors.dangerSoft, AppColors.danger),
        PillTone.blue => (const Color(0xFFE6EEFA), const Color(0xFF2F5D9A)),
        PillTone.grey => (const Color(0xFFEEF1EF), AppColors.textMuted),
        PillTone.ink => (AppColors.ink, Colors.white),
      };

  @override
  Widget build(BuildContext context) {
    final (bg, fg) = colors(tone);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(AppRadii.pill)),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        if (dot) ...[
          Container(width: 5, height: 5, decoration: BoxDecoration(color: fg, shape: BoxShape.circle)),
          const SizedBox(width: 5),
        ],
        Text(label, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: fg)),
      ]),
    );
  }
}

/// A grey rounded tag for a category ("Electricity", "Lift").
class TagChip extends StatelessWidget {
  const TagChip(this.label, {super.key});
  final String label;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2.5),
        decoration: BoxDecoration(
          color: const Color(0xFFF3F6F4),
          borderRadius: BorderRadius.circular(6),
          border: Border.all(color: AppColors.border),
        ),
        child:
            Text(label, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: AppColors.textMuted)),
      );
}

/// The white card used across the prototype, with the soft shadow and a press effect when
/// it can be tapped.
class AppCard extends StatelessWidget {
  const AppCard({super.key, required this.child, this.onTap, this.padding = const EdgeInsets.all(16), this.margin});
  final Widget child;
  final VoidCallback? onTap;
  final EdgeInsetsGeometry padding;
  final EdgeInsetsGeometry? margin;

  @override
  Widget build(BuildContext context) => Padding(
        padding: margin ?? EdgeInsets.zero,
        child: PressScale(
          enabled: onTap != null,
          child: DecoratedBox(
            decoration: cardDecoration(),
            child: Material(
              color: Colors.transparent,
              borderRadius: BorderRadius.circular(AppRadii.card),
              clipBehavior: Clip.antiAlias,
              child: InkWell(onTap: onTap, child: Padding(padding: padding, child: child)),
            ),
          ),
        ),
      );
}

/// The small bold label the prototype puts above each form field ("Category", "Title (0/100)").
class FieldLabel extends StatelessWidget {
  const FieldLabel(this.text, {super.key, this.hint});
  final String text;

  /// Muted text after the label, such as a character count.
  final String? hint;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 6, top: 4),
        child: Text.rich(TextSpan(children: [
          TextSpan(text: text, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: AppColors.text)),
          if (hint != null)
            TextSpan(text: ' $hint', style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
        ])),
      );
}

/// A pale green note with an icon ("Your apartment code is attached automatically").
class InfoNote extends StatelessWidget {
  const InfoNote({super.key, required this.child, this.icon = Icons.check_circle_outline, this.tone = PillTone.green});
  final Widget child;
  final IconData icon;
  final PillTone tone;

  @override
  Widget build(BuildContext context) {
    final (bg, fg) = StatusPill.colors(tone);
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(AppRadii.button),
        border: Border.all(color: fg.withValues(alpha: 0.2)),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(icon, size: 17, color: fg),
        const SizedBox(width: 10),
        Expanded(
          child: DefaultTextStyle.merge(style: TextStyle(fontSize: 12.5, color: fg, height: 1.4), child: child),
        ),
      ]),
    );
  }
}

/// The apartment code in the prototype's pale green mono pill.
class AptCodeTag extends StatelessWidget {
  const AptCodeTag(this.code, {super.key, this.struck = false});
  final String code;
  final bool struck;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 3),
        decoration: BoxDecoration(color: const Color(0xFFE3F2EA), borderRadius: BorderRadius.circular(5)),
        child: Text(code,
            style: TextStyle(
              fontFamily: AppFonts.mono,
              fontSize: 11,
              color: AppColors.forest,
              decoration: struck ? TextDecoration.lineThrough : null,
            )),
      );
}
