import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/version_check.dart';

/// Opens the store page. Returns false when there is no usable link or no app opened it.
Future<bool> openUpdateLink(String? url) async {
  final uri = updateUri(url);
  if (uri == null) return false;
  try {
    return await launchUrl(uri, mode: LaunchMode.externalApplication);
  } catch (_) {
    return false;
  }
}

const _openFailed = "Couldn't open the store. Please update ApartmentLedger from the Play Store.";

/// Shown instead of everything else while the installed version is below the server's minimum.
class UpdateRequiredScreen extends ConsumerWidget {
  const UpdateRequiredScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final url = ref.watch(versionCheckProvider).valueOrNull?.updateUrl;
    return Scaffold(
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const Icon(Icons.system_update, size: 56),
              const SizedBox(height: 16),
              Text('Update required',
                  textAlign: TextAlign.center, style: Theme.of(context).textTheme.headlineSmall),
              const SizedBox(height: 8),
              const Text(
                'This version of ApartmentLedger is no longer supported. Install the latest version to continue.',
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 24),
              FilledButton(
                onPressed: () async {
                  final messenger = ScaffoldMessenger.of(context);
                  if (!await openUpdateLink(url)) {
                    messenger.showSnackBar(const SnackBar(content: Text(_openFailed)));
                  }
                },
                child: const Text('Update'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Puts a dismissible "new version available" banner above [child] when the server
/// reports a newer version. Used from `MaterialApp.router(builder: ...)`.
class UpdateBannerHost extends ConsumerWidget {
  const UpdateBannerHost({super.key, required this.child});
  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final check = ref.watch(versionCheckProvider).valueOrNull;
    final dismissed = ref.watch(updateBannerDismissedProvider);
    if (check?.status != VersionStatus.updateAvailable || dismissed) return child;
    return Column(
      children: [
        Material(
          child: SafeArea(
            bottom: false,
            child: MaterialBanner(
              content: const Text('A new version of ApartmentLedger is available.'),
              leading: const Icon(Icons.system_update),
              actions: [
                TextButton(
                  onPressed: () => ref.read(updateBannerDismissedProvider.notifier).state = true,
                  child: const Text('Later'),
                ),
                TextButton(
                  onPressed: () async {
                    final messenger = ScaffoldMessenger.maybeOf(context);
                    if (!await openUpdateLink(check?.updateUrl)) {
                      messenger?.showSnackBar(const SnackBar(content: Text(_openFailed)));
                    }
                  },
                  child: const Text('Update'),
                ),
              ],
            ),
          ),
        ),
        // The banner already covers the status bar, so pages below must not pad for it again.
        Expanded(child: MediaQuery.removePadding(context: context, removeTop: true, child: child)),
      ],
    );
  }
}
