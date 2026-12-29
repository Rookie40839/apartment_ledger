import 'package:flutter/widgets.dart';

import '../core/theme.dart';

/// The ApartmentLedger symbol: an open account book whose two pages are two apartment blocks.
/// The windows are cut out, so the background shows through. Same drawing as
/// frontend/public/favicon.svg.
class LogoMark extends StatelessWidget {
  const LogoMark({super.key, required this.size});
  final double size;

  @override
  Widget build(BuildContext context) => CustomPaint(size: Size.square(size), painter: const _LogoPainter());
}

class _LogoPainter extends CustomPainter {
  const _LogoPainter();

  // Points on a 100 x 100 square.
  static const _pages = [
    [Offset(6, 10), Offset(46, 24), Offset(46, 94), Offset(6, 80)],
    [Offset(17, 30), Offset(35, 36.3), Offset(35, 48.3), Offset(17, 42)],
    [Offset(17, 52), Offset(35, 58.3), Offset(35, 70.3), Offset(17, 64)],
    [Offset(94, 28), Offset(54, 42), Offset(54, 94), Offset(94, 80)],
  ];
  static const _entry = [Offset(63, 59), Offset(85, 51.3), Offset(85, 63.3), Offset(63, 71)];

  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.width / 100, size.height / 100);
    final pages = Path()..fillType = PathFillType.evenOdd;
    for (final p in _pages) {
      pages.addPolygon(p, true);
    }
    canvas.drawPath(pages, Paint()..color = const Color(0xFFFFFFFF));
    canvas.drawPath(Path()..addPolygon(_entry, true), Paint()..color = AppColors.warning);
  }

  @override
  bool shouldRepaint(_LogoPainter oldDelegate) => false;
}
