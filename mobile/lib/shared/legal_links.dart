import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';

import '../core/theme.dart';

/// Where the public privacy and terms pages live. Set `--dart-define=SITE_URL=https://...` when the
/// site moves to its own domain. Google Play needs the privacy policy to be reachable inside the app.
const _siteUrl = String.fromEnvironment('SITE_URL');
const siteUrl = _siteUrl == '' ? 'https://apartment-ledger.duckdns.org' : _siteUrl;

Future<void> _open(BuildContext context, String page) async {
  final messenger = ScaffoldMessenger.of(context);
  final uri = Uri.parse('$siteUrl/$page');
  var opened = false;
  try {
    opened = await launchUrl(uri, mode: LaunchMode.externalApplication);
  } catch (_) {
    // Shown below.
  }
  if (!opened) messenger.showSnackBar(SnackBar(content: Text('Could not open $uri')));
}

/// "Privacy policy" and "Terms of use". With [agree], a line above them says that creating the account
/// accepts both: it goes right by the button that creates an account.
class LegalLinks extends StatelessWidget {
  const LegalLinks({super.key, this.agree = false});
  final bool agree;

  @override
  Widget build(BuildContext context) {
    final style = TextButton.styleFrom(
        foregroundColor: AppColors.textMuted, textStyle: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600));
    return Column(children: [
      if (agree)
        const Text('By creating an account you agree to our terms of use and privacy policy.',
            textAlign: TextAlign.center, style: TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
      Wrap(alignment: WrapAlignment.center, children: [
        TextButton(style: style, onPressed: () => _open(context, 'terms.html'), child: const Text('Terms of use')),
        TextButton(style: style, onPressed: () => _open(context, 'privacy.html'), child: const Text('Privacy policy')),
      ]),
    ]);
  }
}
