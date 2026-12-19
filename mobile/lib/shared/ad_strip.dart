import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';

import '../core/theme.dart';
import '../features/ads/ads_repository.dart';

/// Where an ad goes: under the top bar, or at the end of a screen's scroll.
enum AdPlacement { top, bottom }

/// DS2: a house ad from our backend, labelled "AD". It takes no space while loading, when
/// there is no ad, on an error, and on ad-free screens, so it never leaves an empty gap.
class AdStrip extends ConsumerWidget {
  const AdStrip({super.key, required this.placement, required this.screen});

  final AdPlacement placement;

  /// The screen it is on, such as "HOME"; the server refuses ad-free screens as a second guard.
  final String screen;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ad = ref.watch(adProvider((placement == AdPlacement.top ? 'TOP' : 'BOTTOM', screen))).valueOrNull;
    if (ad == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: HouseAdCard(ad: ad),
    );
  }
}

/// The ad itself, as in the prototype: a pale card with a dashed edge, a grey "AD" tag, a
/// coloured tile with the advertiser's initials (or their image), the name and one line.
/// Links open in the external browser, and only when they are https.
class HouseAdCard extends StatelessWidget {
  const HouseAdCard({super.key, required this.ad});
  final HouseAd ad;

  /// Tile colours for the initials, picked by the advertiser's name so each keeps its colour.
  static const _tileColors = [
    Color(0xFF2F5D8A),
    Color(0xFF8A3B5C),
    Color(0xFFA8650E),
    Color(0xFF1B8562),
    Color(0xFF5B4A9E),
  ];

  static String initials(String title) {
    final words =
        title.trim().split(RegExp(r'\s+')).where((w) => w.isNotEmpty && RegExp(r'[A-Za-z0-9]').hasMatch(w[0])).toList();
    if (words.isEmpty) return 'AD';
    return (words.length == 1
            ? words.first.substring(0, words.first.length.clamp(1, 2))
            : '${words[0][0]}${words[1][0]}')
        .toUpperCase();
  }

  @override
  Widget build(BuildContext context) {
    final link = ad.safeLink;
    final tile = _tileColors[ad.title.codeUnits.fold<int>(0, (a, b) => a + b) % _tileColors.length];
    return Semantics(
      label: 'Advertisement',
      child: CustomPaint(
        foregroundPainter: const _DashedBorderPainter(radius: 14, color: Color(0xFFCFD8D2)),
        child: Material(
          color: const Color(0xD9FFFFFF),
          borderRadius: BorderRadius.circular(14),
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            onTap: link == null ? null : () => launchUrl(link, mode: LaunchMode.externalApplication),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
              child: Row(children: [
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 3),
                  decoration: BoxDecoration(color: const Color(0xFFEEF2EF), borderRadius: BorderRadius.circular(6)),
                  child: const Text('AD',
                      style: TextStyle(
                          fontFamily: AppFonts.mono, fontSize: 9.5, color: AppColors.textMuted, letterSpacing: 0.5)),
                ),
                const SizedBox(width: 10),
                ClipRRect(
                  borderRadius: BorderRadius.circular(8),
                  child: SizedBox(
                    width: 32,
                    height: 32,
                    child: ad.imageUrl != null
                        ? Image.network(
                            ad.imageUrl!,
                            fit: BoxFit.cover,
                            errorBuilder: (_, __, ___) => _InitialsTile(text: initials(ad.title), color: tile),
                          )
                        : _InitialsTile(text: initials(ad.title), color: tile),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child:
                      Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                    Text(ad.title,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13, color: AppColors.text)),
                    if (ad.body != null)
                      Text(ad.body!,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(fontSize: 11.5, color: AppColors.textMuted)),
                  ]),
                ),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

class _InitialsTile extends StatelessWidget {
  const _InitialsTile({required this.text, required this.color});
  final String text;
  final Color color;

  @override
  Widget build(BuildContext context) => ColoredBox(
        color: color,
        child: Center(
          child: Text(text, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 12)),
        ),
      );
}

class _DashedBorderPainter extends CustomPainter {
  const _DashedBorderPainter({required this.radius, required this.color});
  final double radius;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1;
    final path = Path()..addRRect(RRect.fromRectAndRadius(Offset.zero & size, Radius.circular(radius)).deflate(0.5));
    for (final metric in path.computeMetrics()) {
      for (double d = 0; d < metric.length; d += 7) {
        canvas.drawPath(metric.extractPath(d, d + 3.5), paint);
      }
    }
  }

  @override
  bool shouldRepaint(_DashedBorderPainter old) => old.color != color || old.radius != radius;
}
