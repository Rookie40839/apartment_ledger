import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

/// Upper-case monospace label with wide letter-spacing ("DECEMBER 2026 · COLLECTIONS").
class EyebrowLabel extends StatelessWidget {
  const EyebrowLabel(this.text, {super.key, this.color});
  final String text;
  final Color? color;

  @override
  Widget build(BuildContext context) => Text(
        text.toUpperCase(),
        style: color == null ? kMonoLabel : kMonoLabel.copyWith(color: color),
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
      );
}
