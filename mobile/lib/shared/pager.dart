import 'package:material_ui/material_ui.dart';

import '../core/paging.dart';
import '../core/theme.dart';

/// Under a long list: which rows these are, and the way to the others. Nothing when it all fits on one page.
class Pager extends StatelessWidget {
  const Pager({super.key, required this.page, required this.onPage});

  final PageOf<Object?> page;
  final ValueChanged<int> onPage;

  @override
  Widget build(BuildContext context) {
    if (!page.hasPrevious && !page.hasNext) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 10),
      child: Row(children: [
        Expanded(child: Text(page.range, style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted))),
        IconButton.outlined(
          tooltip: 'Previous page',
          onPressed: page.hasPrevious ? () => onPage(page.page - 1) : null,
          icon: const Icon(Icons.chevron_left),
        ),
        const SizedBox(width: 8),
        IconButton.outlined(
          tooltip: 'Next page',
          onPressed: page.hasNext ? () => onPage(page.page + 1) : null,
          icon: const Icon(Icons.chevron_right),
        ),
      ]),
    );
  }
}
