import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'motion.dart';

/// Icon tile colours of the prototype's shortcut tiles.
enum QuickTone { green, amber, blue, ink, red, violet }

class QuickAction {
  const QuickAction(this.icon, this.label, this.onTap, {this.tone = QuickTone.green});
  final IconData icon;
  final String label;
  final VoidCallback onTap;
  final QuickTone tone;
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
    final (bg, fg) = switch (action.tone) {
      QuickTone.green => (AppColors.actionSoft, AppColors.forest),
      QuickTone.amber => (const Color(0xFFFFF1D9), const Color(0xFFB0700E)),
      QuickTone.blue => (const Color(0xFFE6EEFA), const Color(0xFF2F5D9A)),
      QuickTone.ink => (AppColors.ink, Colors.white),
      QuickTone.red => (AppColors.dangerSoft, AppColors.danger),
      QuickTone.violet => (const Color(0xFFEDE9FA), const Color(0xFF5B4A9E)),
    };
    return PressScale(
      child: DecoratedBox(
        decoration: cardDecoration(radius: 14),
        child: Material(
          color: Colors.transparent,
          borderRadius: const BorderRadius.all(Radius.circular(14)),
          child: InkWell(
            customBorder: const RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(14))),
            onTap: action.onTap,
            child: Padding(
              padding: const EdgeInsets.all(6),
              child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                Container(
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(color: bg, borderRadius: const BorderRadius.all(Radius.circular(10))),
                  child: Icon(action.icon, size: 19, color: fg),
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
        ),
      ),
    );
  }
}
