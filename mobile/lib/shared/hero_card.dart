import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'amount_text.dart';
import 'eyebrow_label.dart';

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

  @override
  Widget build(BuildContext context) {
    final colors = overdue ? const [AppColors.overdue, AppColors.overdueEnd] : const [AppColors.forest, AppColors.forestDark];
    const soft = Color(0xCCFFFFFF);
    return DecoratedBox(
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadii.card),
        gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: colors),
      ),
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
          EyebrowLabel(eyebrow, color: overdue ? soft : AppColors.warning),
          const SizedBox(height: 10),
          Row(crossAxisAlignment: CrossAxisAlignment.baseline, textBaseline: TextBaseline.alphabetic, children: [
            Flexible(child: AmountText(amountPaise, fontSize: 36, color: Colors.white)),
            if (trailing != null) ...[
              const SizedBox(width: 8),
              Text(trailing!, style: const TextStyle(color: soft, fontSize: 14)),
            ],
          ]),
          if (progress != null) ...[
            const SizedBox(height: 12),
            ClipRRect(
              borderRadius: BorderRadius.circular(AppRadii.pill),
              child: LinearProgressIndicator(
                value: progress!.clamp(0.0, 1.0),
                minHeight: 6,
                color: AppColors.warning,
                backgroundColor: const Color(0x33FFFFFF),
              ),
            ),
          ],
          if (subLine != null) ...[
            const SizedBox(height: 10),
            Text(subLine!, style: const TextStyle(color: soft, fontSize: 13)),
          ],
          if (linkText != null) ...[
            const SizedBox(height: 12),
            InkWell(
              onTap: onLink,
              child: Text('$linkText →',
                  style: const TextStyle(color: AppColors.warning, fontWeight: FontWeight.w600, fontSize: 14)),
            ),
          ],
        ]),
      ),
    );
  }
}
