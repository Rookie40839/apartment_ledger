import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'motion.dart';

/// A white card with a label, a big value, a small caption and an optional bar (0..1).
/// [value] is a widget so an [AmountText] or a plain count can go there.
class StatTile extends StatelessWidget {
  const StatTile({super.key, required this.label, required this.value, this.caption, this.progress, this.onTap});

  final String label;
  final Widget value;
  final String? caption;
  final double? progress;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => PressScale(
        enabled: onTap != null,
        child: DecoratedBox(
          decoration: cardDecoration(radius: 14),
          child: Material(
          color: Colors.transparent,
          borderRadius: BorderRadius.circular(14),
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            onTap: onTap,
            child: Padding(
              padding: const EdgeInsets.all(14),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                Text(label,
                    style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted, fontWeight: FontWeight.w500)),
                const SizedBox(height: 6),
                DefaultTextStyle.merge(
                  style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700, color: AppColors.text),
                  child: value,
                ),
                if (caption != null) ...[
                  const SizedBox(height: 4),
                  Text(caption!, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
                ],
                if (progress != null) ...[
                  const SizedBox(height: 8),
                  AnimatedBar(value: progress!, height: 5),
                ],
              ]),
            ),
          ),
          ),
        ),
      );
}

/// A count for a [StatTile] that counts up: "118", "9".
class StatCount extends StatelessWidget {
  const StatCount(this.value, {super.key, this.color});
  final int value;
  final Color? color;

  @override
  Widget build(BuildContext context) => CountUpText(value, style: TextStyle(color: color));
}
