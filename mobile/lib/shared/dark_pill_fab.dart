import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

/// The dark ink pill for a screen's main create action ("Raise new complaint").
class DarkPillFab extends StatelessWidget {
  const DarkPillFab({super.key, required this.label, required this.onPressed, this.icon = LucideIcons.plus});

  final String label;
  final IconData icon;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) => FloatingActionButton.extended(
        heroTag: null,
        backgroundColor: AppColors.ink,
        foregroundColor: Colors.white,
        shape: const StadiumBorder(),
        elevation: 6,
        highlightElevation: 2,
        onPressed: onPressed,
        icon: Icon(icon, size: 20),
        label: Text(label, style: const TextStyle(fontWeight: FontWeight.w600)),
      );
}
