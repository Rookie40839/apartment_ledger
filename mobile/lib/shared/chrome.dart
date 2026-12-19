import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'motion.dart';

/// What the top bar shows while the screen under it scrolls, as in the prototype: once the
/// large page title has scrolled away, the bar's title becomes that page's name ("My
/// complaints") and a green line under the bar shows how far down the page is.
class ChromeController extends ChangeNotifier {
  String? _title;
  double _progress = 0;

  /// The page title to show in the bar, or null for "ApartmentLedger".
  String? get title => _title;

  /// 0..1: how far the current screen is scrolled.
  double get progress => _progress;

  void setTitle(String? t) {
    if (t == _title) return;
    _title = t;
    notifyListeners();
  }

  void setProgress(double p) {
    final v = p.isNaN ? 0.0 : p.clamp(0.0, 1.0);
    if ((v - _progress).abs() < 0.002) return;
    _progress = v;
    notifyListeners();
  }

  void reset() {
    if (_title == null && _progress == 0) return;
    _title = null;
    _progress = 0;
    notifyListeners();
  }
}

/// Gives the screens of a shell its [ChromeController]. A screen outside a shell (login,
/// registration) has none, and [Chrome.maybeOf] returns null there.
class Chrome extends InheritedNotifier<ChromeController> {
  const Chrome({super.key, required ChromeController controller, required super.child}) : super(notifier: controller);

  static ChromeController? maybeOf(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<Chrome>()?.notifier;

  /// Without listening: for screens that only write to the controller.
  static ChromeController? read(BuildContext context) => context.getInheritedWidgetOfExactType<Chrome>()?.notifier;
}

/// Wraps a shell's body (under a [Chrome]): reports vertical scrolling of the visible screen to the controller
/// and fades the body in when the bottom tab changes.
class ChromeScope extends StatefulWidget {
  const ChromeScope(
      {super.key, required this.controller, required this.tabIndex, required this.location, required this.child});

  final ChromeController controller;
  final int tabIndex;

  /// The current route; a new screen starts with the plain bar.
  final String location;
  final Widget child;

  @override
  State<ChromeScope> createState() => _ChromeScopeState();
}

class _ChromeScopeState extends State<ChromeScope> with SingleTickerProviderStateMixin {
  late final AnimationController _fade = AnimationController(vsync: this, duration: Motion.medium, value: 1);

  @override
  void didUpdateWidget(ChromeScope old) {
    super.didUpdateWidget(old);
    if (old.tabIndex != widget.tabIndex) {
      _fade.forward(from: 0);
    }
    if (old.tabIndex != widget.tabIndex || old.location != widget.location) {
      // After this frame: resetting notifies the bar, which may not rebuild during a build.
      WidgetsBinding.instance.addPostFrameCallback((_) => widget.controller.reset());
    }
  }

  @override
  void dispose() {
    _fade.dispose();
    super.dispose();
  }

  bool _onScroll(ScrollNotification n) {
    // Only the screen's own vertical list: not carousels, tables or nested lists.
    if (n.depth != 0 || n.metrics.axis != Axis.vertical) return false;
    final max = n.metrics.maxScrollExtent;
    widget.controller.setProgress(max <= 0 ? 0 : n.metrics.pixels / max);
    return false;
  }

  @override
  Widget build(BuildContext context) {
    final t = CurvedAnimation(parent: _fade, curve: Motion.curve);
    return NotificationListener<ScrollNotification>(
      onNotification: _onScroll,
      child: Motion.enabled(context)
          ? FadeTransition(
              opacity: t,
              child: AnimatedBuilder(
                animation: t,
                builder: (_, child) => Transform.translate(offset: Offset(0, 10 * (1 - t.value)), child: child),
                child: widget.child,
              ),
            )
          : widget.child,
    );
  }
}

/// Watches the scroll position of the list it is in and tells the [ChromeController] to show
/// [title] in the top bar once this widget has scrolled out of view. Only the visible screen
/// writes: screens kept alive behind other tabs have their tickers turned off.
class CollapsingTitleWatcher extends StatefulWidget {
  const CollapsingTitleWatcher({super.key, required this.title, required this.child});

  final String title;
  final Widget child;

  @override
  State<CollapsingTitleWatcher> createState() => _CollapsingTitleWatcherState();
}

class _CollapsingTitleWatcherState extends State<CollapsingTitleWatcher> {
  ScrollPosition? _position;
  ChromeController? _chrome;
  bool _shown = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _chrome = Chrome.read(context);
    final p = Scrollable.maybeOf(context)?.position;
    if (p != _position) {
      _position?.removeListener(_check);
      _position = p?..addListener(_check);
    }
    if (!TickerMode.valuesOf(context).enabled) return;
    // A screen that comes back into view takes the bar again.
    WidgetsBinding.instance.addPostFrameCallback((_) => _check(force: true));
  }

  void _check({bool force = false}) {
    if (!mounted || _chrome == null || !TickerMode.valuesOf(context).enabled) return;
    final box = context.findRenderObject() as RenderBox?;
    final viewport = _position == null ? null : Scrollable.maybeOf(context)?.context.findRenderObject() as RenderBox?;
    if (box == null || !box.attached || viewport == null || !viewport.attached) return;
    final top = box.localToGlobal(Offset.zero, ancestor: viewport).dy;
    final gone = top + box.size.height * 0.6 < 0;
    if (gone == _shown && !force) return;
    _shown = gone;
    _chrome!.setTitle(gone ? widget.title : null);
  }

  @override
  void dispose() {
    _position?.removeListener(_check);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}

/// The app bar for a screen opened over a tab. Inside a shell the top bar already has the
/// back button for routed screens, so this one drops its own arrow there and only carries
/// the screen's name, actions and tabs. Screens opened with Navigator.push keep the arrow.
class SubPageAppBar extends StatelessWidget implements PreferredSizeWidget {
  const SubPageAppBar({super.key, this.title, this.actions, this.bottom, this.leading, this.toolbarHeight});

  final Widget? title;
  final List<Widget>? actions;
  final PreferredSizeWidget? bottom;
  final Widget? leading;
  final double? toolbarHeight;

  @override
  Size get preferredSize => Size.fromHeight((toolbarHeight ?? 52) + (bottom?.preferredSize.height ?? 0));

  @override
  Widget build(BuildContext context) {
    final routed = ModalRoute.of(context)?.settings is Page;
    final topBarHasBack = Chrome.read(context) != null && routed;
    return AppBar(
      title: title,
      actions: actions,
      bottom: bottom,
      leading: leading,
      toolbarHeight: toolbarHeight ?? 52,
      automaticallyImplyLeading: !topBarHasBack,
      titleSpacing: topBarHasBack ? 16 : null,
      titleTextStyle: const TextStyle(
          fontFamily: AppFonts.sans,
          fontSize: 22,
          fontWeight: FontWeight.w700,
          color: AppColors.text,
          letterSpacing: -0.4),
    );
  }
}
