import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

/// Two to four segments in a pale track; the selected one is a white raised pill
/// ("Flats / Residents", "Tickets / Analytics").
class SegmentedTabs<T> extends StatelessWidget {
  const SegmentedTabs({super.key, required this.segments, required this.selected, required this.onChanged});

  final List<(T, String)> segments;
  final T selected;
  final ValueChanged<T> onChanged;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(4),
        decoration: BoxDecoration(
          color: AppColors.border.withValues(alpha: 0.6),
          borderRadius: BorderRadius.circular(AppRadii.button),
        ),
        child: Row(children: [
          for (final (value, label) in segments)
            Expanded(
              child: Semantics(
                selected: value == selected,
                button: true,
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: () => onChanged(value),
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 150),
                    padding: const EdgeInsets.symmetric(vertical: 10),
                    decoration: BoxDecoration(
                      color: value == selected ? AppColors.surface : Colors.transparent,
                      borderRadius: BorderRadius.circular(AppRadii.input),
                      border: value == selected ? Border.all(color: AppColors.border) : null,
                    ),
                    alignment: Alignment.center,
                    child: Text(
                      label,
                      style: TextStyle(
                        fontWeight: value == selected ? FontWeight.w700 : FontWeight.w500,
                        color: value == selected ? AppColors.text : AppColors.textMuted,
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ]),
      );
}
