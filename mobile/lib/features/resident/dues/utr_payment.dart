import '../../../core/money.dart';
import 'dues_repository.dart';

// M1: the rules for paying the society directly and submitting the UTR. The same checks as
// SubmittedPaymentService on the server, which has the final say. Nothing here marks a bill paid:
// only the committee's confirmation on the server does.

const paymentMethods = [
  ('UPI', 'UPI'),
  ('NEFT', 'NEFT'),
  ('BANK_TRANSFER', 'Bank transfer'),
  ('CHEQUE', 'Cheque'),
];

const maxPendingPerBill = 3;
const maxPaymentNote = 500;

/// Today in India, where the server checks payment dates, whatever the phone's time zone.
DateTime indiaToday([DateTime? now]) {
  final t = (now ?? DateTime.now()).toUtc().add(const Duration(hours: 5, minutes: 30));
  return DateTime(t.year, t.month, t.day);
}

/// The first payment date the server takes for a bill: 31 days before its month starts.
DateTime earliestPaymentDate(String billingMonth) {
  final m = DateTime.parse(billingMonth);
  return DateTime(m.year, m.month, 1 - 31);
}

class UtrFormCheck {
  const UtrFormCheck({this.amountPaise, this.amountError, this.utrError, this.dateError, this.noteError});
  final int? amountPaise;
  final String? amountError;
  final String? utrError;
  final String? dateError;
  final String? noteError;

  bool get ok => amountError == null && utrError == null && dateError == null && noteError == null;
}

UtrFormCheck checkUtrForm({
  required String amountText,
  required String utr,
  required DateTime date,
  required String note,
  required int payablePaise,
  required String billingMonth,
  DateTime? today,
}) {
  final paise = parseRupeesToPaise(amountText);
  final day = DateTime(date.year, date.month, date.day);
  return UtrFormCheck(
    amountPaise: paise,
    amountError: paise == null || paise <= 0
        ? 'Enter the amount you paid, for example 2500 or 2500.50.'
        : paise > payablePaise
            ? 'This bill only needs ${formatPaise(payablePaise)} more.'
            : null,
    // The server also ignores spaces and letter case.
    utrError: RegExp(r'^[A-Za-z0-9]{6,30}$').hasMatch(utr.replaceAll(RegExp(r'\s'), ''))
        ? null
        : 'Enter the UTR: 6 to 30 letters and digits.',
    dateError: day.isAfter(today ?? indiaToday())
        ? 'The payment date cannot be in the future.'
        : day.isBefore(earliestPaymentDate(billingMonth))
            ? 'That date is too long before this bill.'
            : null,
    noteError: note.trim().length > maxPaymentNote ? 'Keep the note to $maxPaymentNote characters.' : null,
  );
}

/// What to say about a bill's submitted payments: one is waiting, or the latest was rejected.
class BillSubmission {
  const BillSubmission.waiting() : rejectedNote = null;
  const BillSubmission.rejected(String this.rejectedNote);
  final String? rejectedNote;

  bool get isWaiting => rejectedNote == null;
  String get label => isWaiting ? 'Payment submitted' : 'Rejected: $rejectedNote';
}

/// Null when there is nothing to say: none submitted, or the latest was confirmed.
BillSubmission? billSubmission(String billId, List<Payment> payments) {
  final mine = payments.where((p) => p.billId == billId && p.submittedAt != null).toList()
    ..sort((a, b) => b.submittedAt!.compareTo(a.submittedAt!));
  if (mine.any((p) => p.isWaiting)) return const BillSubmission.waiting();
  if (mine.isNotEmpty && mine.first.isRejected) return BillSubmission.rejected(mine.first.rejectionReason);
  return null;
}
