import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/motion.dart';

/// The RSVP answers, in the prototype's order and words.
const rsvpAnswers = [('ATTENDING', 'Attending'), ('NOT_ATTENDING', 'Not going'), ('MAYBE', 'Maybe')];

String rsvpLabel(String? answer) => rsvpAnswers.firstWhere((a) => a.$1 == answer, orElse: () => ('', '')).$2;

/// "6d 7h 50m" until [at]; "Starting now" once it has passed.
String countdownText(DateTime at, DateTime now) {
  final d = at.difference(now);
  if (d.isNegative) return 'Starting now';
  final days = d.inDays, hours = d.inHours % 24, minutes = d.inMinutes % 60;
  return [if (days > 0) '${days}d', if (days > 0 || hours > 0) '${hours}h', '${minutes}m'].join(' ');
}

/// A live countdown that updates every minute. [builder] draws the text.
class Countdown extends StatefulWidget {
  const Countdown({super.key, required this.at, required this.builder});
  final DateTime at;
  final Widget Function(BuildContext, String) builder;

  @override
  State<Countdown> createState() => _CountdownState();
}

class _CountdownState extends State<Countdown> {
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 30), (_) {
      if (mounted) setState(() {});
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.builder(context, countdownText(widget.at, DateTime.now()));
}

/// The pale-green pill with the time left ("6d 7h 50m"), top right of a meeting card.
class CountdownPill extends StatelessWidget {
  const CountdownPill({super.key, required this.at});
  final DateTime at;

  @override
  Widget build(BuildContext context) => Countdown(
        at: at,
        builder: (_, text) => Container(
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
          decoration: BoxDecoration(color: AppColors.actionSoft, borderRadius: BorderRadius.circular(8)),
          child: Text(text,
              style: const TextStyle(
                  fontFamily: AppFonts.mono, fontSize: 11, fontWeight: FontWeight.w500, color: AppColors.forest)),
        ),
      );
}

/// Attending / Not going / Maybe in a pale track; the chosen answer is a white raised pill.
/// [busy] dims it while an answer is being sent.
class RsvpSegments extends StatelessWidget {
  const RsvpSegments({super.key, required this.selected, required this.onChanged, this.busy = false});
  final String? selected;
  final ValueChanged<String> onChanged;
  final bool busy;

  @override
  Widget build(BuildContext context) {
    return AnimatedOpacity(
      opacity: busy ? 0.6 : 1,
      duration: Motion.fast,
      child: Container(
        padding: const EdgeInsets.all(4),
        decoration: BoxDecoration(color: const Color(0xFFEEF2EF), borderRadius: BorderRadius.circular(AppRadii.button)),
        child: Row(children: [
          for (final (value, label) in rsvpAnswers)
            Expanded(
              child: Semantics(
                button: true,
                selected: value == selected,
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: busy ? null : () => onChanged(value),
                  child: AnimatedContainer(
                    duration: Motion.fast,
                    padding: const EdgeInsets.symmetric(vertical: 9),
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: value == selected ? AppColors.surface : Colors.transparent,
                      borderRadius: BorderRadius.circular(AppRadii.input),
                      border: Border.all(color: value == selected ? AppColors.border : Colors.transparent),
                      boxShadow: value == selected
                          ? const [BoxShadow(color: Color(0x1410241D), blurRadius: 4, offset: Offset(0, 1))]
                          : null,
                    ),
                    child: Text(label,
                        style: TextStyle(
                          fontSize: 12.5,
                          fontWeight: value == selected ? FontWeight.w700 : FontWeight.w500,
                          color: value == selected ? AppColors.text : AppColors.textMuted,
                        )),
                  ),
                ),
              ),
            ),
        ]),
      ),
    );
  }
}
