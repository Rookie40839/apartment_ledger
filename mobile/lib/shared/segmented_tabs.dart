import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'motion.dart';

/// Two to four segments in a pale track; a white raised pill slides to the selected one
/// ("Flats / Residents", "Tickets / Analytics").
class SegmentedTabs<T> extends StatelessWidget {
  const SegmentedTabs({super.key, required this.segments, required this.selected, required this.onChanged});

  final List<(T, String)> segments;
  final T selected;
  final ValueChanged<T> onChanged;

  @override
  Widget build(BuildContext context) {
    final index = segments.indexWhere((s) => s.$1 == selected).clamp(0, segments.length - 1);
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(
        color: const Color(0xFFE2E9E4),
        borderRadius: BorderRadius.circular(AppRadii.button),
      ),
      child: Stack(children: [
        Positioned.fill(
          child: AnimatedAlign(
            duration: Motion.medium,
            curve: Motion.curve,
            alignment: Alignment(segments.length == 1 ? 0 : -1 + 2 * index / (segments.length - 1), 0),
            child: FractionallySizedBox(
              widthFactor: 1 / segments.length,
              heightFactor: 1,
              child: Container(
                decoration: BoxDecoration(
                  color: AppColors.surface,
                  borderRadius: BorderRadius.circular(AppRadii.input),
                  boxShadow: const [BoxShadow(color: Color(0x1A10241D), blurRadius: 6, offset: Offset(0, 2))],
                ),
              ),
            ),
          ),
        ),
        Row(children: [
          for (final (value, label) in segments)
            Expanded(
              child: Semantics(
                selected: value == selected,
                button: true,
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: () => onChanged(value),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 4),
                    child: AnimatedDefaultTextStyle(
                      duration: Motion.fast,
                      textAlign: TextAlign.center,
                      style: TextStyle(
                        fontFamily: AppFonts.sans,
                        fontSize: 13.5,
                        fontWeight: value == selected ? FontWeight.w700 : FontWeight.w500,
                        color: value == selected ? AppColors.text : AppColors.textMuted,
                      ),
                      child: Text(label, textAlign: TextAlign.center),
                    ),
                  ),
                ),
              ),
            ),
        ]),
      ]),
    );
  }
}
