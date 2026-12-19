import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'amount_text.dart';
import 'eyebrow_label.dart';
import 'motion.dart';

/// The forest-green card at the top of a home screen: eyebrow, big amount, a sub-line,
/// an optional progress bar (0..1) and an optional link. [overdue] switches to the maroon
/// "overdue, pay today" colours.
class HeroCard extends StatelessWidget {
  const HeroCard({
    super.key,
    required this.eyebrow,
    required this.amountPaise,
    this.trailing,
    this.subLine,
    this.progress,
    this.linkText,
    this.onLink,
    this.overdue = false,
    this.compact = false,
  });

  final String eyebrow;
  final int amountPaise;

  /// Small text after the amount, such as "of ₹24.6L".
  final String? trailing;
  final String? subLine;
  final double? progress;
  final String? linkText;
  final VoidCallback? onLink;
  final bool overdue;

  /// Shows the amount short ("₹18.4L"), for society-wide totals.
  final bool compact;

  @override
  Widget build(BuildContext context) {
    final colors =
        overdue ? const [Color(0xFF6E2318), AppColors.overdue] : const [AppColors.forest, AppColors.forestDark];
    const soft = Color(0xD9FFFFFF);
    return Container(
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadii.card + 2),
        gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: colors),
        boxShadow: [BoxShadow(color: colors.last.withValues(alpha: 0.35), blurRadius: 18, offset: const Offset(0, 8))],
      ),
      child: Stack(children: [
        // The prototype's decoration: a thin ring and a soft rounded block in the corner.
        Positioned(
          right: -70,
          top: -40,
          child: Container(
            width: 230,
            height: 230,
            decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: const Color(0x22FFFFFF))),
          ),
        ),
        Positioned(
          right: -26,
          bottom: -34,
          child: Transform.rotate(
            angle: -0.35,
            child: Container(
              width: 140,
              height: 120,
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(28),
                gradient: LinearGradient(
                  colors: overdue
                      ? const [Color(0x33E0A070), Color(0x10E0A070)]
                      : const [Color(0x2ED9C27A), Color(0x0AD9C27A)],
                ),
              ),
            ),
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 18, 20, 20),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
            EyebrowLabel(eyebrow, color: overdue ? soft : AppColors.warning),
            const SizedBox(height: 8),
            Row(crossAxisAlignment: CrossAxisAlignment.baseline, textBaseline: TextBaseline.alphabetic, children: [
              Flexible(child: AmountText(amountPaise, fontSize: 40, color: Colors.white, currencyScale: compact ? 0.8 : 0.5, compact: compact)),
              if (trailing != null) ...[
                const SizedBox(width: 8),
                Text(trailing!, style: const TextStyle(color: soft, fontSize: 14, fontWeight: FontWeight.w500)),
              ],
            ]),
            if (progress != null) ...[
              const SizedBox(height: 12),
              AnimatedBar(value: progress!, color: AppColors.warning, background: const Color(0x33FFFFFF), height: 5),
            ],
            if (subLine != null) ...[
              const SizedBox(height: 10),
              Text(subLine!, style: const TextStyle(color: soft, fontSize: 13, height: 1.4)),
            ],
            if (linkText != null) ...[
              const SizedBox(height: 14),
              if (overdue)
                PressScale(
                  child: FilledButton(
                    onPressed: onLink,
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.white,
                      foregroundColor: AppColors.overdue,
                      minimumSize: const Size(0, 44),
                      padding: const EdgeInsets.symmetric(horizontal: 18),
                    ),
                    child: Text(linkText!),
                  ),
                )
              else
                InkWell(
                  onTap: onLink,
                  child: Text('$linkText →',
                      style: const TextStyle(color: AppColors.warning, fontWeight: FontWeight.w700, fontSize: 14)),
                ),
            ],
          ]),
        ),
      ]),
    );
  }
}
