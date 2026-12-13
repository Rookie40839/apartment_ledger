import 'package:material_ui/material_ui.dart';

import '../core/money.dart';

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
  });

  final int paise;
  final double fontSize;
  final Color? color;
  final FontWeight fontWeight;

  /// The ₹ sign's size relative to [fontSize].
  final double currencyScale;
  final bool alwaysShowPaise;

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
    final p = parts(paise, alwaysShowPaise: alwaysShowPaise);
    final base = DefaultTextStyle.of(context).style.copyWith(
          fontSize: fontSize,
          fontWeight: fontWeight,
          color: color,
          letterSpacing: fontSize >= 24 ? -0.5 : null,
          fontFeatures: const [FontFeature.tabularFigures()],
        );
    return Semantics(
      label: formatPaise(paise),
      excludeSemantics: true,
      child: Text.rich(
        TextSpan(style: base, children: [
          if (p.sign.isNotEmpty) TextSpan(text: p.sign),
          TextSpan(text: '₹', style: base.copyWith(fontSize: fontSize * currencyScale, fontWeight: FontWeight.w600)),
          TextSpan(text: p.rupees),
          if (p.paise.isNotEmpty) TextSpan(text: p.paise, style: base.copyWith(fontSize: fontSize * 0.7)),
        ]),
        maxLines: 1,
        softWrap: false,
        overflow: TextOverflow.fade,
      ),
    );
  }
}
