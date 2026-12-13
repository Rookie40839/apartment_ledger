import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

/// A scrolling row of single-choice chips ("All / Paid / Pending / Overdue"); the selected
/// chip is dark ink with white text.
class FilterChips<T> extends StatelessWidget {
  const FilterChips({super.key, required this.options, required this.selected, required this.onSelected});

  final List<(T, String)> options;
  final T selected;
  final ValueChanged<T> onSelected;

  @override
  Widget build(BuildContext context) => SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(children: [
          for (final (value, label) in options)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: ChoiceChip(
                label: Text(label),
                selected: value == selected,
                showCheckmark: false,
                labelStyle: TextStyle(
                  fontFamily: AppFonts.sans,
                  color: value == selected ? Colors.white : AppColors.text,
                  fontWeight: value == selected ? FontWeight.w600 : FontWeight.w500,
                ),
                onSelected: (_) => onSelected(value),
              ),
            ),
        ]),
      );
}
