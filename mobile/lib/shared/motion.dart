import 'package:material_ui/material_ui.dart';

/// Motion from the Canva prototype: numbers count up, cards rise into place one after
/// another, bars fill, and taps press the card in slightly. Everything is skipped when the
/// phone asks for reduced motion (Settings > Accessibility > Remove animations), so the
/// final values show at once.
class Motion {
  static const fast = Duration(milliseconds: 180);
  static const medium = Duration(milliseconds: 320);
  static const countUp = Duration(milliseconds: 1100);
  static const entrance = Duration(milliseconds: 520);

  /// Gap between two cards of a staggered list.
  static const stagger = Duration(milliseconds: 55);

  /// Cards after this many start together, so a long list does not keep the user waiting.
  static const maxStaggered = 10;

  static const curve = Curves.easeOutCubic;

  /// False when the platform asks for reduced motion.
  static bool enabled(BuildContext context) => !(MediaQuery.maybeDisableAnimationsOf(context) ?? false);
}

/// Animates a number from where it was (0 on first build) to [value] and builds the
/// widget for each step. Used for amounts ("₹5,200") and counts ("118").
class CountUp extends StatefulWidget {
  const CountUp({super.key, required this.value, required this.builder, this.duration = Motion.countUp});

  final num value;
  final Duration duration;
  final Widget Function(BuildContext context, double value) builder;

  @override
  State<CountUp> createState() => _CountUpState();
}

class _CountUpState extends State<CountUp> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(vsync: this, duration: widget.duration);
  late Animation<double> _a;
  double _from = 0;

  @override
  void initState() {
    super.initState();
    _a = Tween<double>(begin: 0, end: widget.value.toDouble())
        .animate(CurvedAnimation(parent: _c, curve: Curves.easeOutExpo));
    _c.forward();
  }

  @override
  void didUpdateWidget(CountUp old) {
    super.didUpdateWidget(old);
    if (old.value != widget.value) {
      _from = _a.value;
      _a = Tween<double>(begin: _from, end: widget.value.toDouble())
          .animate(CurvedAnimation(parent: _c, curve: Curves.easeOutCubic));
      _c
        ..duration = Motion.medium * 2
        ..forward(from: 0);
    }
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (!Motion.enabled(context)) return widget.builder(context, widget.value.toDouble());
    return AnimatedBuilder(
      animation: _a,
      builder: (context, _) => widget.builder(context, _c.isCompleted ? widget.value.toDouble() : _a.value),
    );
  }
}

/// A whole number that counts up: "118", "9", "2.4" with [decimals].
class CountUpText extends StatelessWidget {
  const CountUpText(this.value, {super.key, this.style, this.decimals = 0, this.suffix = ''});

  final num value;
  final TextStyle? style;
  final int decimals;
  final String suffix;

  @override
  Widget build(BuildContext context) => Semantics(
        label: '${value.toStringAsFixed(decimals)}$suffix',
        excludeSemantics: true,
        child: CountUp(
          value: value,
          builder: (_, v) => Text('${v.toStringAsFixed(decimals)}$suffix',
              style: (style ?? const TextStyle()).copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
        ),
      );
}

/// Fades a child in while it rises [offset] pixels, after [delay]. Plays once.
class Entrance extends StatefulWidget {
  const Entrance(
      {super.key, required this.child, this.delay = Duration.zero, this.offset = 14, this.duration = Motion.entrance});

  /// Entrance for the [index]th card of a list: each starts [Motion.stagger] after the last.
  factory Entrance.staggered(int index, {Key? key, required Widget child}) => Entrance(
        key: key,
        delay: Motion.stagger * (index < Motion.maxStaggered ? index : Motion.maxStaggered),
        child: child,
      );

  final Widget child;
  final Duration delay;
  final double offset;
  final Duration duration;

  @override
  State<Entrance> createState() => _EntranceState();
}

class _EntranceState extends State<Entrance> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(vsync: this, duration: widget.duration + widget.delay);
  late final Animation<double> _t = CurvedAnimation(
    parent: _c,
    curve: Interval(
      widget.delay.inMicroseconds / (widget.duration + widget.delay).inMicroseconds,
      1,
      curve: Motion.curve,
    ),
  );

  @override
  void initState() {
    super.initState();
    _c.forward();
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (!Motion.enabled(context)) return widget.child;
    return AnimatedBuilder(
      animation: _t,
      child: widget.child,
      builder: (_, child) => Opacity(
        opacity: _t.value,
        child: Transform.translate(offset: Offset(0, widget.offset * (1 - _t.value)), child: child),
      ),
    );
  }
}

/// Wraps each child in a staggered [Entrance], for the children of a ListView or Column.
/// Spacers (SizedBox) are passed through without counting as a card.
List<Widget> staggered(List<Widget> children) {
  var i = 0;
  return [
    for (final c in children)
      if (c is SizedBox && c.child == null) c else Entrance.staggered(i++, child: c),
  ];
}

/// A rounded bar that fills from 0 to [value] (0..1) when it first shows, and slides to
/// a new value when it changes.
class AnimatedBar extends StatelessWidget {
  const AnimatedBar({
    super.key,
    required this.value,
    this.color = const Color(0xFF1B8562),
    this.background = const Color(0xFFDFE5E1),
    this.height = 6,
  });

  final double value;
  final Color color;
  final Color background;
  final double height;

  @override
  Widget build(BuildContext context) {
    final v = value.isNaN ? 0.0 : value.clamp(0.0, 1.0);
    Widget bar(double t) => ClipRRect(
          borderRadius: BorderRadius.circular(height),
          child: SizedBox(
            height: height,
            child: Stack(children: [
              Positioned.fill(child: ColoredBox(color: background)),
              FractionallySizedBox(
                widthFactor: t,
                heightFactor: 1,
                child: DecoratedBox(
                  decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(height)),
                ),
              ),
            ]),
          ),
        );
    if (!Motion.enabled(context)) return bar(v);
    return Semantics(
      value: '${(v * 100).round()}%',
      child: TweenAnimationBuilder<double>(
        tween: Tween(begin: 0, end: v),
        duration: const Duration(milliseconds: 1000),
        curve: Curves.easeOutQuart,
        builder: (_, t, __) => bar(t),
      ),
    );
  }
}

/// Presses its child in to [scale] while a finger is down, like the cards in the prototype.
/// It only animates; the tap itself is handled by the child (an InkWell or button).
class PressScale extends StatefulWidget {
  const PressScale({super.key, required this.child, this.scale = 0.97, this.enabled = true});

  final Widget child;
  final double scale;
  final bool enabled;

  @override
  State<PressScale> createState() => _PressScaleState();
}

class _PressScaleState extends State<PressScale> {
  bool _down = false;

  void _set(bool v) {
    if (_down != v && mounted) setState(() => _down = v);
  }

  @override
  Widget build(BuildContext context) {
    if (!widget.enabled || !Motion.enabled(context)) return widget.child;
    return Listener(
      onPointerDown: (_) => _set(true),
      onPointerUp: (_) => _set(false),
      onPointerCancel: (_) => _set(false),
      child: AnimatedScale(
        scale: _down ? widget.scale : 1,
        duration: Motion.fast,
        curve: Curves.easeOut,
        child: widget.child,
      ),
    );
  }
}

/// The page transition for pushed screens: the new page fades in while sliding up a little,
/// and the old one fades back. Matches the prototype's soft screen changes.
class FadeRiseTransitionsBuilder extends PageTransitionsBuilder {
  const FadeRiseTransitionsBuilder();

  @override
  Widget buildTransitions<T>(
    PageRoute<T> route,
    BuildContext context,
    Animation<double> animation,
    Animation<double> secondaryAnimation,
    Widget child,
  ) {
    final enter = CurvedAnimation(parent: animation, curve: Motion.curve, reverseCurve: Curves.easeInCubic);
    final exit = CurvedAnimation(parent: secondaryAnimation, curve: Curves.easeOut);
    return FadeTransition(
      opacity: Tween<double>(begin: 1, end: 0.6).animate(exit),
      child: FadeTransition(
        opacity: enter,
        child: SlideTransition(
          position: Tween<Offset>(begin: const Offset(0, 0.04), end: Offset.zero).animate(enter),
          child: child,
        ),
      ),
    );
  }
}
