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

/// The ad itself: "AD" tag, optional image, title and one line of text. Links open in the
/// external browser, and only when they are https.
class HouseAdCard extends StatelessWidget {
  const HouseAdCard({super.key, required this.ad});
  final HouseAd ad;

  @override
  Widget build(BuildContext context) {
    final link = ad.safeLink;
    return Semantics(
      label: 'Advertisement',
      child: Material(
        color: AppColors.surface,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(AppRadii.button),
          side: const BorderSide(color: AppColors.border),
        ),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: link == null ? null : () => launchUrl(link, mode: LaunchMode.externalApplication),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
            child: Row(children: [
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                decoration: BoxDecoration(
                  border: Border.all(color: AppColors.border),
                  borderRadius: BorderRadius.circular(6),
                ),
                child: const Text('AD', style: TextStyle(fontFamily: AppFonts.mono, fontSize: 10, color: AppColors.textMuted)),
              ),
              const SizedBox(width: 10),
              if (ad.imageUrl != null) ...[
                ClipRRect(
                  borderRadius: BorderRadius.circular(8),
                  child: Image.network(
                    ad.imageUrl!,
                    width: 36,
                    height: 36,
                    fit: BoxFit.cover,
                    errorBuilder: (_, __, ___) => const SizedBox.shrink(),
                  ),
                ),
                const SizedBox(width: 10),
              ],
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                  Text(ad.title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontWeight: FontWeight.w600, color: AppColors.text)),
                  if (ad.body != null)
                    Text(ad.body!,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
                ]),
              ),
              if (link != null) const Icon(Icons.open_in_new, size: 16, color: AppColors.textMuted),
            ]),
          ),
        ),
      ),
    );
  }
}
