import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../core/money.dart';
import '../../../core/theme.dart';
import '../../../shared/eyebrow_label.dart';
import 'dues_repository.dart';
import '../../../shared/motion.dart';
import '../../../shared/page_header.dart';

/// Opens a upi:// link. False when no app on the phone handles it.
final upiLauncherProvider = Provider<Future<bool> Function(Uri)>((_) => (uri) async {
      try {
        return await launchUrl(uri, mode: LaunchMode.externalApplication);
      } on PlatformException {
        return false;
      }
    });

/// M1: where to pay the society, and the way to the UTR form. Never marks anything paid.
class PayToSocietyCard extends ConsumerWidget {
  const PayToSocietyCard({super.key, required this.details, required this.waitingCount, this.onSubmit});

  final SocietyPaymentDetails details;

  /// Payments for this bill that wait for the committee.
  final int waitingCount;

  /// Opens the UTR form; null when the server would refuse another payment now.
  final VoidCallback? onSubmit;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final d = details;
    if (!d.configured) {
      return const _Frame([Text('Your society has not added payment details yet.')]);
    }
    if (onSubmit == null) {
      return _Frame([
        Text(d.payablePaise <= 0
            ? 'The full amount is waiting for your committee to confirm.'
            : '$waitingCount payments for this bill are waiting for confirmation. '
                'You can submit another once your committee has checked them.'),
      ]);
    }
    return _Frame([
      Text('Pay ${formatPaise(d.payablePaise)} from any UPI or bank app, then enter the UTR.'),
      const SizedBox(height: 8),
      _Detail('Payee', d.payeeName),
      _Detail('UPI ID', d.upiVpa, copy: true),
      _Detail('Account name', d.bankAccountName),
      _Detail('Account number', d.bankAccountNumber, copy: true),
      _Detail('IFSC', d.ifsc, copy: true),
      _Detail('Bank', d.bankName),
      if (d.upiQrUrl != null) ...[
        const SizedBox(height: 12),
        Center(
          child: Image.network(
            d.upiQrUrl!,
            width: 200,
            height: 200,
            semanticLabel: 'UPI QR code for your society',
            errorBuilder: (_, __, ___) =>
                const Text('Could not load the QR image.', style: TextStyle(color: AppColors.textMuted)),
          ),
        ),
      ],
      const SizedBox(height: 16),
      if (d.upiLink != null) ...[
        OutlinedButton.icon(
          onPressed: () => _openUpi(context, ref, Uri.parse(d.upiLink!)),
          icon: const Icon(Icons.open_in_new, size: 18),
          label: const Text('Open UPI app'),
        ),
        const SizedBox(height: 8),
      ],
      PressScale(
        child: FilledButton.icon(
          onPressed: onSubmit,
          icon: const Icon(LucideIcons.shieldCheck, size: 18),
          label: const Text('I have paid: enter UTR'),
        ),
      ),
    ]);
  }

  Future<void> _openUpi(BuildContext context, WidgetRef ref, Uri link) async {
    final messenger = ScaffoldMessenger.of(context);
    if (!await ref.read(upiLauncherProvider)(link)) {
      messenger.showSnackBar(
          const SnackBar(content: Text('No UPI app could open this. Copy the details and pay from any app.')));
    }
  }
}

class _Frame extends StatelessWidget {
  const _Frame(this.children);
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => AppCard(
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Row(children: [
            const Expanded(child: EyebrowLabel('Payment method')),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
              decoration: BoxDecoration(color: AppColors.actionSoft, borderRadius: BorderRadius.circular(AppRadii.pill)),
              child: const Text('UPI or bank transfer',
                  style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: AppColors.forest)),
            ),
          ]),
          const SizedBox(height: 10),
          ...children,
        ]),
      );
}

class _Detail extends StatelessWidget {
  const _Detail(this.label, this.value, {this.copy = false});
  final String label;
  final String? value;
  final bool copy;

  @override
  Widget build(BuildContext context) {
    final v = value;
    if (v == null || v.isEmpty) return const SizedBox.shrink();
    return Row(children: [
      SizedBox(width: 118, child: Text(label, style: const TextStyle(color: AppColors.textMuted, fontSize: 13.5))),
      Expanded(
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 8),
          child: SelectableText(v,
              textAlign: TextAlign.right, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 13.5)),
        ),
      ),
      if (copy)
        IconButton(
          tooltip: 'Copy $label',
          icon: const Icon(LucideIcons.copy, size: 16),
          onPressed: () async {
            final messenger = ScaffoldMessenger.of(context);
            await Clipboard.setData(ClipboardData(text: v));
            messenger.showSnackBar(SnackBar(content: Text('$label copied.')));
          },
        ),
    ]);
  }
}
