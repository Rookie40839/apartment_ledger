import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/providers.dart';

/// A monthly bill. All amounts are paise.
class Bill {
  const Bill({
    required this.id,
    required this.billingMonth,
    required this.baseAmountPaise,
    required this.lateFeePaise,
    required this.totalPaise,
    required this.amountPaidPaise,
    required this.status,
    this.writtenOffPaise = 0,
    this.dueDate,
    this.description,
    this.aptCode,
  });

  final String id;
  final String billingMonth; // yyyy-MM-dd
  final int baseAmountPaise;
  final int lateFeePaise;
  final int totalPaise;
  final int amountPaidPaise;
  final int writtenOffPaise; // dues the committee gave up on; no longer owed
  final String status; // PENDING, PAID, PARTIALLY_PAID, OVERDUE, VOID, WRITTEN_OFF
  final String? dueDate;
  final String? description;
  final String? aptCode; // flat code, set on admin lists

  int get outstandingPaise => totalPaise - amountPaidPaise - writtenOffPaise;
  bool get isPaid => status == 'PAID' || (status != 'VOID' && totalPaise > 0 && amountPaidPaise >= totalPaise);
  bool get isPayable => !isPaid && status != 'VOID' && status != 'CANCELLED' && outstandingPaise > 0;

  factory Bill.fromJson(Map<String, dynamic> j) => Bill(
        id: jsonStr(j, 'id'),
        billingMonth: jsonStr(j, 'billingMonth'),
        baseAmountPaise: jsonInt(j, 'baseAmountPaise'),
        lateFeePaise: j['lateFeePaise'] is num ? (j['lateFeePaise'] as num).toInt() : 0,
        totalPaise: jsonInt(j, 'totalPaise'),
        amountPaidPaise: j['amountPaidPaise'] is num ? (j['amountPaidPaise'] as num).toInt() : 0,
        writtenOffPaise: j['writtenOffPaise'] is num ? (j['writtenOffPaise'] as num).toInt() : 0,
        status: jsonStr(j, 'status'),
        dueDate: jsonStrOrNull(j, 'dueDate'),
        description: jsonStrOrNull(j, 'description'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
      );
}

/// V3: who did one step of a payment, and when. Only the admin lists carry it.
class PaymentActor {
  const PaymentActor({required this.name, this.role, this.at});
  final String name;
  final String? role; // RESIDENT, ADMIN, ACCOUNTANT, SUPER_ADMIN; null when the system did it
  final DateTime? at;

  static PaymentActor? fromJson(Object? json) => json is Map<String, dynamic>
      ? PaymentActor(
          name: jsonStr(json, 'name'),
          role: jsonStrOrNull(json, 'role'),
          at: DateTime.tryParse(jsonStrOrNull(json, 'at') ?? ''),
        )
      : null;
}

class Payment {
  const Payment({
    required this.id,
    required this.billId,
    required this.amountPaise,
    required this.status,
    this.paymentMethod,
    this.paymentDate,
    this.aptCode,
    this.referenceId,
    this.notes,
    this.submittedAt,
    this.reviewNote,
    this.reviewedAt,
    this.enteredBy,
    this.confirmedBy,
    this.rejectedBy,
  });

  final String id;
  final String billId;
  final int amountPaise;
  final String status; // PENDING, SUBMITTED, CONFIRMED, FAILED, FLAGGED
  final String? paymentMethod;
  final String? paymentDate;
  final String? aptCode;
  final String? referenceId;
  final String? notes;
  final DateTime? submittedAt; // set when the resident submitted it with a UTR
  final String? reviewNote; // why the committee rejected it
  final DateTime? reviewedAt; // when the committee decided; the resident list has no names

  // Admin lists only. Null on an old payment whose person was never stored.
  final PaymentActor? enteredBy;
  final PaymentActor? confirmedBy;
  final PaymentActor? rejectedBy;

  bool get hasReceipt => status == 'CONFIRMED';
  bool get isWaiting => status == 'SUBMITTED';
  bool get isRejected => status == 'FAILED';
  String get rejectionReason => reviewNote == null || reviewNote!.isEmpty ? 'No reason given' : reviewNote!;

  factory Payment.fromJson(Map<String, dynamic> j) => Payment(
        id: jsonStr(j, 'id'),
        billId: jsonStr(j, 'billId'),
        amountPaise: jsonInt(j, 'amountPaise'),
        status: jsonStr(j, 'status'),
        paymentMethod: jsonStrOrNull(j, 'paymentMethod'),
        paymentDate: jsonStrOrNull(j, 'paymentDate'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        referenceId: jsonStrOrNull(j, 'referenceId'),
        notes: jsonStrOrNull(j, 'notes'),
        submittedAt: DateTime.tryParse(jsonStrOrNull(j, 'submittedAt') ?? ''),
        reviewNote: jsonStrOrNull(j, 'reviewNote'),
        reviewedAt: DateTime.tryParse(jsonStrOrNull(j, 'reviewedAt') ?? ''),
        enteredBy: PaymentActor.fromJson(j['enteredBy']),
        confirmedBy: PaymentActor.fromJson(j['confirmedBy']),
        rejectedBy: PaymentActor.fromJson(j['rejectedBy']),
      );
}

class LedgerEntry {
  const LedgerEntry({
    required this.date,
    required this.description,
    required this.debitPaise,
    required this.creditPaise,
    required this.runningBalancePaise,
  });

  final String date; // ISO timestamp
  final String description;
  final int debitPaise;
  final int creditPaise;
  final int runningBalancePaise;

  factory LedgerEntry.fromJson(Map<String, dynamic> j) => LedgerEntry(
        date: jsonStr(j, 'date'),
        description: jsonStrOrNull(j, 'description') ?? '',
        debitPaise: jsonInt(j, 'debitPaise'),
        creditPaise: jsonInt(j, 'creditPaise'),
        runningBalancePaise: jsonInt(j, 'runningBalancePaise'),
      );
}

/// Where residents pay the society directly (M1). [payablePaise] is what the bill still needs:
/// outstanding minus payments waiting for the committee.
class SocietyPaymentDetails {
  const SocietyPaymentDetails({
    required this.configured,
    this.upiVpa,
    this.payeeName,
    this.bankAccountName,
    this.bankAccountNumber,
    this.ifsc,
    this.bankName,
    this.upiQrUrl,
    this.upiLink,
    this.payablePaise = 0,
  });

  final bool configured;
  final String? upiVpa;
  final String? payeeName;
  final String? bankAccountName;
  final String? bankAccountNumber;
  final String? ifsc;
  final String? bankName;
  final String? upiQrUrl;
  final String? upiLink;
  final int payablePaise;

  /// For one transfer of [paise] over several bills. [upiLink] carries one bill's amount, so it is left out.
  SocietyPaymentDetails forTotal(int paise) => SocietyPaymentDetails(
        configured: configured,
        upiVpa: upiVpa,
        payeeName: payeeName,
        bankAccountName: bankAccountName,
        bankAccountNumber: bankAccountNumber,
        ifsc: ifsc,
        bankName: bankName,
        upiQrUrl: upiQrUrl,
        payablePaise: paise,
      );

  factory SocietyPaymentDetails.fromJson(Map<String, dynamic> j) => SocietyPaymentDetails(
        configured: jsonBool(j, 'configured'),
        upiVpa: jsonStrOrNull(j, 'upiVpa'),
        payeeName: jsonStrOrNull(j, 'payeeName'),
        bankAccountName: jsonStrOrNull(j, 'bankAccountName'),
        bankAccountNumber: jsonStrOrNull(j, 'bankAccountNumber'),
        ifsc: jsonStrOrNull(j, 'ifsc'),
        bankName: jsonStrOrNull(j, 'bankName'),
        upiQrUrl: jsonStrOrNull(j, 'upiQrUrl'),
        upiLink: jsonStrOrNull(j, 'upiLink'),
        payablePaise: jsonInt(j, 'payablePaise'),
      );
}

/// The part of one transfer that pays one bill.
typedef Allocation = ({String billId, int amountPaise});

abstract class DuesRepository {
  Future<List<Bill>> bills();
  Future<List<Payment>> payments();
  Future<List<LedgerEntry>> ledger();
  Future<SocietyPaymentDetails> paymentDetails(String billId);

  /// One transfer for one or more bills. Waits for the committee; no bill changes until they confirm it.
  Future<void> submitPayment({
    required List<Allocation> allocations,
    required String method,
    required String utr,
    required String paymentDate, // yyyy-MM-dd
    String? note,
    int extraPaise = 0, // L2: kept as credit for the flat once confirmed
  });
  Future<Uint8List> receipt(String paymentId);

  /// DS3 (RES-04): the caller's own flat statement as a PDF (FT4's GET /resident/accounting/ledger/pdf).
  Future<Uint8List> ledgerPdf();

  /// The flat's credit with the society (RESIDENT_ADVANCE), in paise. 0 when there is none.
  Future<int> advanceBalance();
}

class DioDuesRepository implements DuesRepository {
  DioDuesRepository(this._dio);
  final Dio _dio;
  static const _base = '/resident/accounting';

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  Future<List<T>> _list<T>(String path, T Function(Map<String, dynamic>) parse) => _run(() async {
        final res = await _dio.get<List<dynamic>>('$_base$path');
        return [for (final item in res.data!) parse(item as Map<String, dynamic>)];
      });

  @override
  Future<List<Bill>> bills() => _list('/bills/flat', Bill.fromJson);

  @override
  Future<int> advanceBalance() => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/advance');
        return jsonInt(res.data!, 'balancePaise');
      });

  @override
  Future<List<Payment>> payments() => _list('/payments', Payment.fromJson);

  @override
  Future<List<LedgerEntry>> ledger() => _list('/ledger', LedgerEntry.fromJson);

  @override
  Future<SocietyPaymentDetails> paymentDetails(String billId) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/payment-details', queryParameters: {'billId': billId});
        return SocietyPaymentDetails.fromJson(res.data!);
      });

  @override
  Future<void> submitPayment({
    required List<Allocation> allocations,
    required String method,
    required String utr,
    required String paymentDate,
    String? note,
    int extraPaise = 0,
  }) =>
      _run(() async {
        await _dio.post<void>('$_base/payments/submit', data: {
          'allocations': [
            for (final a in allocations) {'billId': a.billId, 'amountPaise': a.amountPaise},
          ],
          'paymentMethod': method,
          'utr': utr,
          'paymentDate': paymentDate,
          if (note != null) 'note': note,
          if (extraPaise > 0) 'extraPaise': extraPaise,
        });
      });

  @override
  Future<Uint8List> receipt(String paymentId) => _run(() async {
        final res = await _dio.get<List<int>>(
          '$_base/payments/$paymentId/receipt',
          options: Options(responseType: ResponseType.bytes),
        );
        return Uint8List.fromList(res.data!);
      });

  @override
  Future<Uint8List> ledgerPdf() => _run(() async {
        final res = await _dio.get<List<int>>(
          '$_base/ledger/pdf',
          options: Options(responseType: ResponseType.bytes),
        );
        return Uint8List.fromList(res.data!);
      });
}

final duesRepositoryProvider =
    Provider<DuesRepository>((ref) => DioDuesRepository(ref.watch(apiClientProvider).dio));

final advanceBalanceProvider =
    FutureProvider.autoDispose<int>((ref) => ref.watch(duesRepositoryProvider).advanceBalance());
final billsProvider = FutureProvider.autoDispose<List<Bill>>((ref) => ref.watch(duesRepositoryProvider).bills());
final paymentsProvider =
    FutureProvider.autoDispose<List<Payment>>((ref) => ref.watch(duesRepositoryProvider).payments());
final paymentDetailsProvider = FutureProvider.autoDispose.family<SocietyPaymentDetails, String>(
    (ref, billId) => ref.watch(duesRepositoryProvider).paymentDetails(billId));
final ledgerProvider =
    FutureProvider.autoDispose<List<LedgerEntry>>((ref) => ref.watch(duesRepositoryProvider).ledger());
