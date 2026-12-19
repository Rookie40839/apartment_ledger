import 'package:material_ui/material_ui.dart';

import '../core/money.dart';
import 'motion.dart';

/// An amount from paise with Indian grouping (via [formatPaise]) and a smaller ₹,
/// as in the Canva hero cards: "₹5,200". Zero paise are hidden unless [alwaysShowPaise];
/// screen readers always hear the full amount.
class AmountText extends StatelessWidget {
  const AmountText(
    this.paise, {
    super.key,
    this.fontSize = 16,
    this.color,
    this.fontWeight = FontWeight.w700,
    this.currencyScale = 0.6,
    this.alwaysShowPaise = false,
    this.animate = true,
    this.compact = false,
  });

  final int paise;
  final double fontSize;
  final Color? color;
  final FontWeight fontWeight;

  /// The ₹ sign's size relative to [fontSize].
  final double currencyScale;
  final bool alwaysShowPaise;

  /// Counts up from 0 (or from the last value) as in the prototype. Off in table cells.
  final bool animate;

  /// Short form for big figures: "₹18.4L" instead of "₹18,40,000".
  final bool compact;

  /// The parts drawn: sign, digits with grouping, and the paise (".50", or "" when hidden).
  static ({String sign, String rupees, String paise}) parts(int paise, {bool alwaysShowPaise = false}) {
    final full = formatPaise(paise); // "-₹1,23,456.50"
    final sign = full.startsWith('-') ? '-' : '';
    final body = full.substring(sign.length + 1); // drop the sign and "₹"
    final dot = body.lastIndexOf('.');
    final fraction = body.substring(dot);
    return (
      sign: sign,
      rupees: body.substring(0, dot),
      paise: (!alwaysShowPaise && fraction == '.00') ? '' : fraction,
    );
  }

  @override
  Widget build(BuildContext context) {
    final text = animate
        ? CountUp(value: paise, builder: (context, v) => _text(context, v.round(), counting: v.round() != paise))
        : _text(context, paise, counting: false);
    return Semantics(label: formatPaise(paise), excludeSemantics: true, child: text);
  }

  Widget _text(BuildContext context, int paise, {required bool counting}) {
    // While counting, whole rupees only, so the paise do not flicker.
    if (compact) {
      final c = compactRupees(paise);
      final neg = c.startsWith('-');
      return _rich(context, neg ? '-' : '', c.substring(neg ? 2 : 1), '');
    }
    final p = parts(counting ? (paise ~/ 100) * 100 : paise, alwaysShowPaise: alwaysShowPaise && !counting);
    return _rich(context, p.sign, p.rupees, p.paise);
  }

  Widget _rich(BuildContext context, String sign, String rupees, String fraction) {
    final base = DefaultTextStyle.of(context).style.copyWith(
      fontSize: fontSize,
      fontWeight: fontWeight,
      color: color,
      letterSpacing: fontSize >= 30 ? 0.5 : null,
      fontFeatures: const [FontFeature.tabularFigures()],
    );
    return Text.rich(
      TextSpan(style: base, children: [
        if (sign.isNotEmpty) TextSpan(text: sign),
        TextSpan(text: '₹', style: base.copyWith(fontSize: fontSize * currencyScale, fontWeight: FontWeight.w600)),
        TextSpan(text: rupees),
        if (fraction.isNotEmpty) TextSpan(text: fraction, style: base.copyWith(fontSize: fontSize * 0.7)),
      ]),
      maxLines: 1,
      softWrap: false,
      overflow: TextOverflow.fade,
    );
  }
}

/// "₹24.6L", "₹3.4K", "₹950": short rupee amounts for charts, tiles and trailing text.
String compactRupees(int paise) {
  if (paise < 0) return '-${compactRupees(-paise)}';
  final rupees = paise / 100;
  if (rupees >= 10000000) return '₹${(rupees / 10000000).toStringAsFixed(1)}Cr';
  if (rupees >= 100000) return '₹${(rupees / 100000).toStringAsFixed(1)}L';
  if (rupees >= 1000) return '₹${(rupees / 1000).toStringAsFixed(1)}K';
  return '₹${rupees.round()}';
}
