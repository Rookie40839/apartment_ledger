import 'package:material_ui/material_ui.dart';

/// Where an ad goes: under the top bar, or at the end of a screen's scroll.
enum AdPlacement { top, bottom }

/// The slot for a house ad (DS2 fills it from the backend). Until then it takes no space,
/// so screens can place it now without leaving an empty gap.
class AdStrip extends StatelessWidget {
  const AdStrip({super.key, required this.placement});
  final AdPlacement placement;

  @override
  Widget build(BuildContext context) => const SizedBox.shrink();
}
