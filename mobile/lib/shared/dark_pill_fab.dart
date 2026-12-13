import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

/// The dark ink pill for a screen's main create action ("Raise new complaint").
class DarkPillFab extends StatelessWidget {
  const DarkPillFab({super.key, required this.label, required this.onPressed, this.icon = Icons.add});

  final String label;
  final IconData icon;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) => FloatingActionButton.extended(
        heroTag: null,
        backgroundColor: AppColors.ink,
        foregroundColor: Colors.white,
        shape: const StadiumBorder(),
        onPressed: onPressed,
        icon: Icon(icon),
        label: Text(label, style: const TextStyle(fontWeight: FontWeight.w600)),
      );
}
