import 'package:material_ui/material_ui.dart';

import '../../../core/money.dart';
import '../../resident/dues/dues_screen.dart' show dateLabel, monthLabel;
import 'billing_repository.dart';

/// L1: "Paid on 10 Dec 2026. Confirming removes ₹50.00 of late fees charged after that date." L2: "₹500.00 will be
/// kept as credit for ZAA001. It will pay November 2026 first." Empty when the payment changes nothing but itself.
List<Widget> paymentReviewLines(BuildContext context, ConfirmPreview preview, String verb, {String? flat}) => [
      if (preview.lateFeeRemovedPaise > 0 || preview.lateFeeAddedPaise > 0) ...[
        const SizedBox(height: 12),
        Text.rich(TextSpan(children: [
          const TextSpan(text: 'Paid on '),
          TextSpan(text: dateLabel(preview.paymentDate), style: const TextStyle(fontWeight: FontWeight.bold)),
          if (preview.lateFeeRemovedPaise > 0)
            TextSpan(text: '. $verb removes ${formatPaise(preview.lateFeeRemovedPaise)} of late fees charged after that date.'),
          if (preview.lateFeeAddedPaise > 0)
            TextSpan(text: '. $verb adds ${formatPaise(preview.lateFeeAddedPaise)} of late fee that was held back while this '
                'payment waited, because it was not paid before the fee was due.'),
        ])),
        const SizedBox(height: 8),
        Text('Check this date on the bank statement.', style: Theme.of(context).textTheme.bodySmall),
      ],
      for (final line in creditLines(preview, flat: flat)) ...[
        const SizedBox(height: 8),
        Text(line, style: const TextStyle(fontWeight: FontWeight.w600)),
      ],
    ];

/// L2: the credit sentences, as plain text (tested on their own).
List<String> creditLines(ConfirmPreview preview, {String? flat}) => [
      if (preview.creditPaise > 0) '${formatPaise(preview.creditPaise)} will be kept as credit for ${flat ?? 'the flat'}.',
      if (preview.creditPaise > 0 && preview.creditPaysMonths.isNotEmpty)
        'It will pay ${preview.creditPaysMonths.map(monthLabel).join(', then ')} first.',
    ];
