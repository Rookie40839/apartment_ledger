import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'eyebrow_label.dart';

/// DS3: a screen's large title, as on the Canva frames: optional eyebrow, bold title, muted line.
class PageHeader extends StatelessWidget {
  const PageHeader({super.key, required this.title, this.subtitle, this.eyebrow});

  final String title;
  final String? subtitle;
  final String? eyebrow;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        if (eyebrow != null) ...[EyebrowLabel(eyebrow!), const SizedBox(height: 6)],
        Text(title,
            style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w700, color: AppColors.text, height: 1.15)),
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
      child: Material(
        color: AppColors.surface,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(AppRadii.card),
          side: const BorderSide(color: AppColors.border),
        ),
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
                  Text(title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: AppColors.text)),
                  if (subtitle != null)
                    Text(subtitle!,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
                ]),
              ),
              trailing ?? (onTap == null ? const SizedBox.shrink() : const Icon(Icons.chevron_right, color: AppColors.textMuted)),
            ]),
          ),
        ),
      ),
    );
  }
}
