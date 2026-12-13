import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

class QuickAction {
  const QuickAction(this.icon, this.label, this.onTap);
  final IconData icon;
  final String label;
  final VoidCallback onTap;
}

/// DS3: square shortcut tiles, as on the Canva home and dashboard screens.
class QuickActions extends StatelessWidget {
  const QuickActions(this.actions, {super.key, this.columns = 4});
  final List<QuickAction> actions;
  final int columns;

  @override
  Widget build(BuildContext context) {
    return GridView.count(
      crossAxisCount: columns,
      shrinkWrap: true,
      physics: const NeverScrollableScrollPhysics(),
      mainAxisSpacing: 10,
      crossAxisSpacing: 10,
      childAspectRatio: 0.85,
      children: [for (final a in actions) _Tile(a)],
    );
  }
}

class _Tile extends StatelessWidget {
  const _Tile(this.action);
  final QuickAction action;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.all(Radius.circular(14)),
        side: BorderSide(color: AppColors.border),
      ),
      child: InkWell(
        customBorder: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(14))),
        onTap: action.onTap,
        child: Padding(
          padding: const EdgeInsets.all(6),
          child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
            Container(
              width: 38,
              height: 38,
              decoration: const BoxDecoration(
                color: AppColors.actionSoft,
                borderRadius: BorderRadius.all(Radius.circular(10)),
              ),
              child: Icon(action.icon, size: 20, color: AppColors.forest),
            ),
            const SizedBox(height: 8),
            Text(
              action.label,
              textAlign: TextAlign.center,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w500, color: AppColors.text),
            ),
          ]),
        ),
      ),
    );
  }
}
