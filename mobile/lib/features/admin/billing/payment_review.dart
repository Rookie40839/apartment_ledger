import 'package:material_ui/material_ui.dart';

import '../../../core/money.dart';
import '../../resident/dues/dues_screen.dart' show dateLabel;
import 'billing_repository.dart';

/// L1: "Paid on 10 Dec 2026. Confirming removes ₹50.00 of late fees charged after that date." Empty when the
/// payment changes nothing but itself.
List<Widget> paymentReviewLines(BuildContext context, ConfirmPreview preview, String verb) => [
      if (preview.needsReview) ...[
        const SizedBox(height: 12),
        Text.rich(TextSpan(children: [
          const TextSpan(text: 'Paid on '),
          TextSpan(text: dateLabel(preview.paymentDate), style: const TextStyle(fontWeight: FontWeight.bold)),
          TextSpan(text: '. $verb removes ${formatPaise(preview.lateFeeRemovedPaise)} of late fees charged after that date.'),
        ])),
        const SizedBox(height: 8),
        Text('Check this date on the bank statement.', style: Theme.of(context).textTheme.bodySmall),
      ],
    ];
