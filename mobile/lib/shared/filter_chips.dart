import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'motion.dart';

/// A scrolling row of single-choice chips ("All / Paid / Pending / Overdue"); the selected
/// chip turns dark ink with white text, with a short colour fade.
class FilterChips<T> extends StatelessWidget {
  const FilterChips({super.key, required this.options, required this.selected, required this.onSelected});

  final List<(T, String)> options;
  final T selected;
  final ValueChanged<T> onSelected;

  @override
  Widget build(BuildContext context) => SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        clipBehavior: Clip.none,
        child: Row(children: [
          for (final (value, label) in options)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: _Chip(label: label, selected: value == selected, onTap: () => onSelected(value)),
            ),
        ]),
      );
}

class _Chip extends StatelessWidget {
  const _Chip({required this.label, required this.selected, required this.onTap});
  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Semantics(
        button: true,
        selected: selected,
        child: PressScale(
          scale: 0.94,
          child: GestureDetector(
            onTap: onTap,
            child: AnimatedContainer(
              duration: Motion.fast,
              curve: Curves.easeOut,
              height: 36,
              padding: const EdgeInsets.symmetric(horizontal: 15),
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: selected ? AppColors.ink : AppColors.surface,
                borderRadius: BorderRadius.circular(AppRadii.pill),
                border: Border.all(color: selected ? AppColors.ink : AppColors.border),
                boxShadow:
                    selected ? const [BoxShadow(color: Color(0x2210241D), blurRadius: 8, offset: Offset(0, 3))] : null,
              ),
              child: AnimatedDefaultTextStyle(
                duration: Motion.fast,
                style: TextStyle(
                  fontFamily: AppFonts.sans,
                  fontSize: 13,
                  color: selected ? Colors.white : AppColors.text,
                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                ),
                child: Text(label),
              ),
            ),
          ),
        ),
      );
}
