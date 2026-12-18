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

/// The most bills one UTR can cover on the server.
const maxBillsPerPayment = 12;

/// Today in India, where the server checks payment dates, whatever the phone's time zone.
DateTime indiaToday([DateTime? now]) {
  final t = (now ?? DateTime.now()).toUtc().add(const Duration(hours: 5, minutes: 30));
  return DateTime(t.year, t.month, t.day);
}

/// The first payment date the server takes for a bill: 180 days before its month starts.
DateTime earliestPaymentDate(String billingMonth) {
  final m = DateTime.parse(billingMonth);
  return DateTime(m.year, m.month, 1 - 180);
}

/// A bill a transfer can pay. [payablePaise] is outstanding minus what already waits for the committee.
class BillToPay {
  const BillToPay({required this.id, required this.billingMonth, required this.payablePaise});
  final String id;
  final String billingMonth;
  final int payablePaise;
}

/// The bills the server would take a payment for now, oldest month first.
List<BillToPay> billsToPay(List<Bill> bills, List<Payment> payments) {
  final result = <BillToPay>[];
  for (final b in bills.where((b) => b.isPayable)) {
    final waiting = payments.where((p) => p.billId == b.id && p.isWaiting);
    final payable = b.outstandingPaise - waiting.fold<int>(0, (sum, p) => sum + p.amountPaise);
    if (payable > 0 && waiting.length < maxPendingPerBill) {
      result.add(BillToPay(id: b.id, billingMonth: b.billingMonth, payablePaise: payable));
    }
  }
  return result..sort((a, b) => a.billingMonth.compareTo(b.billingMonth));
}

/// The first payment date that suits every bill: the latest month decides.
DateTime earliestDateFor(List<BillToPay> bills) =>
    bills.map((b) => earliestPaymentDate(b.billingMonth)).reduce((a, b) => a.isAfter(b) ? a : b);

class UtrFormCheck {
  const UtrFormCheck(
      {this.allocations = const [],
      this.amountErrors = const {},
      this.utrError,
      this.dateError,
      this.noteError,
      this.extraPaise = 0,
      this.extraError});

  /// What goes to each bill. Use it only when [ok].
  final List<Allocation> allocations;

  /// By bill id.
  final Map<String, String> amountErrors;
  final String? utrError;
  final String? dateError;
  final String? noteError;

  /// L2: sent beyond the bills, kept as credit once the committee confirms it. 0 when the field is empty.
  final int extraPaise;
  final String? extraError;

  bool get ok =>
      amountErrors.isEmpty && utrError == null && dateError == null && noteError == null && extraError == null;
}

UtrFormCheck checkUtrForm({
  required List<BillToPay> bills,
  required Map<String, String> amountTexts, // by bill id
  required String utr,
  required DateTime date,
  required String note,
  String extra = '',
  DateTime? today,
}) {
  final extraPaise = extra.trim().isEmpty ? 0 : parseRupeesToPaise(extra);
  final allocations = <Allocation>[];
  final amountErrors = <String, String>{};
  for (final b in bills) {
    final paise = parseRupeesToPaise(amountTexts[b.id] ?? '');
    if (paise == null || paise <= 0) {
      amountErrors[b.id] = 'Enter the amount you paid, for example 2500 or 2500.50.';
    } else if (paise > b.payablePaise) {
      amountErrors[b.id] = 'This bill only needs ${formatPaise(b.payablePaise)} more.';
    } else {
      allocations.add((billId: b.id, amountPaise: paise));
    }
  }
  final day = DateTime(date.year, date.month, date.day);
  return UtrFormCheck(
    allocations: allocations,
    amountErrors: amountErrors,
    // The server also ignores spaces and letter case.
    utrError: RegExp(r'^[A-Za-z0-9]{6,30}$').hasMatch(utr.replaceAll(RegExp(r'\s'), ''))
        ? null
        : 'Enter the UTR: 6 to 30 letters and digits.',
    dateError: day.isAfter(today ?? indiaToday())
        ? 'The payment date cannot be in the future.'
        : day.isBefore(earliestDateFor(bills))
            ? 'That date is too long before ${bills.length > 1 ? 'the latest of these bills' : 'this bill'}.'
            : null,
    noteError: note.trim().length > maxPaymentNote ? 'Keep the note to $maxPaymentNote characters.' : null,
    extraPaise: extraPaise ?? 0,
    extraError: extraPaise == null || extraPaise < 0 ? 'Enter the extra amount, for example 500, or leave it empty.' : null,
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
