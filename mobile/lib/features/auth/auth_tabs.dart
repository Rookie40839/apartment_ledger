import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../core/theme.dart';
import '../../shared/motion.dart';

enum AuthTab {
  resident('Resident', 3),
  admin('Admin', 3),
  register('Register society', 4);

  const AuthTab(this.label, this.flex);
  final String label;
  final int flex; // share of the pill's width; the longest label gets more
}

/// The sign-in tab last used on this phone, so staff do not start on Resident every time.
class SignInTabMemory {
  static const _key = 'sign_in_tab';

  static Future<AuthTab> read() async {
    final saved = (await SharedPreferences.getInstance()).getString(_key);
    return saved == AuthTab.admin.name ? AuthTab.admin : AuthTab.resident;
  }

  static Future<void> save(AuthTab tab) async => (await SharedPreferences.getInstance()).setString(_key, tab.name);
}

/// The see-through pill above the sign-in form (frontend/src/components/AuthTabs.tsx). It only says
/// who a form is for: the server knows each account's role, so signing in works from either tab.
class AuthTabs extends StatelessWidget {
  const AuthTabs({super.key, required this.selected, required this.onChanged});

  final AuthTab selected;
  final ValueChanged<AuthTab> onChanged;

  @override
  Widget build(BuildContext context) {
    final total = AuthTab.values.fold(0, (sum, t) => sum + t.flex);
    final before = AuthTab.values.take(selected.index).fold(0, (sum, t) => sum + t.flex);
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.35),
        borderRadius: BorderRadius.circular(AppRadii.pill),
        border: Border.all(color: Colors.white.withValues(alpha: 0.7)),
      ),
      child: Stack(children: [
        Positioned.fill(
          child: AnimatedAlign(
            duration: Motion.enabled(context) ? Motion.medium : Duration.zero,
            curve: Motion.curve,
            alignment: Alignment(-1 + 2 * before / (total - selected.flex), 0),
            child: FractionallySizedBox(
              widthFactor: selected.flex / total,
              heightFactor: 1,
              child: DecoratedBox(
                decoration: BoxDecoration(
                  color: Colors.white.withValues(alpha: 0.9),
                  borderRadius: BorderRadius.circular(AppRadii.pill),
                  boxShadow: const [BoxShadow(color: Color(0x1A10241D), blurRadius: 6, offset: Offset(0, 2))],
                ),
              ),
            ),
          ),
        ),
        Row(children: [
          for (final tab in AuthTab.values)
            Expanded(
              flex: tab.flex,
              child: Semantics(
                selected: tab == selected,
                button: true,
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: () => onChanged(tab),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 11, horizontal: 4),
                    child: Text(
                      tab.label,
                      textAlign: TextAlign.center,
                      style: TextStyle(
                        fontSize: 13,
                        fontWeight: tab == selected ? FontWeight.w700 : FontWeight.w500,
                        color: tab == selected ? AppColors.text : AppColors.textMuted,
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ]),
      ]),
    );
  }
}
