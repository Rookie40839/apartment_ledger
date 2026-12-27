import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import '../../../core/json.dart';
import '../../../core/providers.dart';
import '../../resident/dues/dues_repository.dart';

class GenerateResult {
  const GenerateResult({required this.created, required this.skippedExisting});
  final int created;
  final int skippedExisting;
}

/// The part of a resident's transfer that pays one bill.
class SubmittedBill {
  const SubmittedBill({required this.billingMonth, required this.amountPaise});
  final String billingMonth;
  final int amountPaise;

  factory SubmittedBill.fromJson(Map<String, dynamic> j) =>
      SubmittedBill(billingMonth: jsonStr(j, 'billingMonth'), amountPaise: jsonInt(j, 'amountPaise'));
}

/// One transfer a resident submitted with its UTR (B2), for one or more bills (V2). Nothing is in the
/// books until it is confirmed.
class SubmittedPayment {
  const SubmittedPayment({
    required this.id,
    required this.amountPaise,
    this.aptCode,
    this.residentName,
    this.bills = const [],
    this.paymentMethod,
    this.utr,
    this.paymentDate,
    this.notes,
    this.enteredBy,
  });

  final String id;
  final int amountPaise;
  final String? aptCode;
  final String? residentName;
  final List<SubmittedBill> bills;
  final String? paymentMethod;
  final String? utr;
  final String? paymentDate;
  final String? notes;
  final PaymentActor? enteredBy;

  factory SubmittedPayment.fromJson(Map<String, dynamic> j) => SubmittedPayment(
        id: jsonStr(j, 'id'),
        amountPaise: jsonInt(j, 'amountPaise'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
        residentName: jsonStrOrNull(j, 'residentName'),
        bills: [
          for (final b in j['allocations'] as List<dynamic>? ?? const []) SubmittedBill.fromJson(b as Map<String, dynamic>),
        ],
        paymentMethod: jsonStrOrNull(j, 'paymentMethod'),
        utr: jsonStrOrNull(j, 'utr'),
        paymentDate: jsonStrOrNull(j, 'paymentDate'),
        notes: jsonStrOrNull(j, 'notes'),
        enteredBy: PaymentActor.fromJson(j['enteredBy']),
      );
}

/// L1: what confirming or recording a payment would do, from the server, before it happens.
class ConfirmPreview {
  const ConfirmPreview({
    this.paymentDate,
    this.lateFeeRemovedPaise = 0,
    this.lateFeeAddedPaise = 0,
    this.creditPaise = 0,
    this.creditPaysMonths = const [],
  });
  final String? paymentDate;
  final int lateFeeRemovedPaise;

  /// A late fee held back while the payment waited, which confirming adds to the bill.
  final int lateFeeAddedPaise;

  /// L2: what becomes credit for the flat, and the months of the open bills it then pays, oldest first.
  final int creditPaise;
  final List<String> creditPaysMonths;

  /// Something the treasurer must see before it happens.
  bool get needsReview => lateFeeRemovedPaise > 0 || lateFeeAddedPaise > 0 || creditPaise > 0;

  /// What the screen showed, so the server can refuse if the payment changed since.
  Map<String, dynamic> get body => {
        'expectedLateFeeRemovedPaise': lateFeeRemovedPaise,
        'expectedCreditPaise': creditPaise,
        'expectedLateFeeAddedPaise': lateFeeAddedPaise,
      };

  factory ConfirmPreview.fromJson(Map<String, dynamic> j) => ConfirmPreview(
        paymentDate: jsonStrOrNull(j, 'paymentDate'),
        lateFeeRemovedPaise: jsonInt(j, 'lateFeeRemovedPaise'),
        lateFeeAddedPaise: (j['lateFeeAddedPaise'] as num?)?.toInt() ?? 0, // absent from older servers
        creditPaise: (j['creditPaise'] as num?)?.toInt() ?? 0, // absent from servers before L2
        creditPaysMonths: [for (final m in (j['creditPaysMonths'] as List?) ?? const []) '$m'],
      );
}

/// W4: dues the committee gave up on, with who did it and why. Only staff can read these.
class BillWriteOff {
  const BillWriteOff({required this.billId, required this.amountPaise, required this.reason, this.by, this.reversed = false});
  final String billId;
  final int amountPaise;
  final String reason;
  final String? by;
  final bool reversed;

  factory BillWriteOff.fromJson(Map<String, dynamic> j) => BillWriteOff(
        billId: jsonStr(j, 'billId'),
        amountPaise: jsonInt(j, 'amountPaise'),
        reason: jsonStr(j, 'reason'),
        by: jsonStrOrNull(j, 'writtenOffBy'),
        reversed: j['reversedAt'] != null,
      );
}

abstract class BillingRepository {
  Future<List<Bill>> bills();
  Future<List<Payment>> payments();
  Future<GenerateResult> generate({required String billingMonth, String? description, bool confirmPastDue = false});
  Future<void> voidBill(String billId, String reason);
  Future<void> waiveLateFee(String billId, String reason);
  Future<void> writeOff(String billId, int amountPaise, String reason);

  /// Undoes everything written off on the bill; it is due again.
  Future<void> reverseWriteOff(String billId, String reason);
  Future<List<BillWriteOff>> writeOffs();
  Future<void> recordOffline({
    required String billId,
    required int amountPaise,
    required String method,
    required String paymentDate,
    String? referenceId,
    String? notes,
    ConfirmPreview? shown,
  });

  /// What [recordOffline] would do to the bill's late fees.
  Future<ConfirmPreview> offlinePreview({required String billId, required int amountPaise, required String paymentDate});
  Future<Uint8List> receipt(String paymentId);

  /// Offline payments the server held back as possible duplicates.
  Future<List<Payment>> flaggedPayments();

  /// Payments residents submitted with a UTR, oldest first.
  Future<List<SubmittedPayment>> submittedPayments();

  /// What [confirmPayment] would do.
  Future<ConfirmPreview> confirmPreview(String paymentId);

  /// Applies a submitted or flagged payment like a normal offline payment. [shown] is the preview the user saw.
  Future<void> confirmPayment(String paymentId, ConfirmPreview shown);

  /// Marks a submitted or flagged payment FAILED. [note] is required.
  Future<void> rejectPayment(String paymentId, String note);
}

class DioBillingRepository implements BillingRepository {
  DioBillingRepository(this._dio);
  final Dio _dio;
  static const _base = '/admin/accounting';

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
  Future<List<Bill>> bills() => _list('/bills', Bill.fromJson);

  @override
  Future<List<Payment>> payments() => _list('/payments', Payment.fromJson);

  @override
  Future<GenerateResult> generate({required String billingMonth, String? description, bool confirmPastDue = false}) => _run(() async {
        final res = await _dio.post<Map<String, dynamic>>('$_base/bills/generate', data: {
          'billingMonth': billingMonth,
          'description': description,
          'confirmPastDue': confirmPastDue,
        });
        return GenerateResult(
          created: jsonInt(res.data!, 'created'),
          skippedExisting: jsonInt(res.data!, 'skippedExisting'),
        );
      });

  @override
  Future<void> voidBill(String id, String reason) =>
      _run(() => _dio.post<void>('$_base/bills/$id/void', queryParameters: {'reason': reason}));

  @override
  Future<void> waiveLateFee(String id, String reason) =>
      _run(() => _dio.post<void>('$_base/bills/$id/waive-late-fee', queryParameters: {'reason': reason}));

  @override
  Future<void> writeOff(String id, int amountPaise, String reason) => _run(
      () => _dio.post<void>('$_base/bills/$id/write-off', data: {'amountPaise': amountPaise, 'reason': reason}));

  @override
  Future<void> reverseWriteOff(String id, String reason) =>
      _run(() => _dio.post<void>('$_base/bills/$id/write-off/reverse', data: {'reason': reason}));

  @override
  Future<List<BillWriteOff>> writeOffs() => _list('/write-offs', BillWriteOff.fromJson);

  @override
  Future<void> recordOffline({
    required String billId,
    required int amountPaise,
    required String method,
    required String paymentDate,
    String? referenceId,
    String? notes,
    ConfirmPreview? shown,
  }) =>
      _run(() => _dio.post<void>('$_base/payments/offline', data: {
            ...?shown?.body,
            'billId': billId,
            'amountPaise': amountPaise,
            'paymentMethod': method,
            'paymentDate': paymentDate,
            'referenceId': referenceId,
            'notes': notes,
          }));

  @override
  Future<List<Payment>> flaggedPayments() => _list('/payments/flagged', Payment.fromJson);

  @override
  Future<List<SubmittedPayment>> submittedPayments() => _list('/payments/submitted', SubmittedPayment.fromJson);

  @override
  Future<ConfirmPreview> offlinePreview({required String billId, required int amountPaise, required String paymentDate}) =>
      _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/payments/offline/preview',
            queryParameters: {'billId': billId, 'amountPaise': amountPaise, 'paymentDate': paymentDate});
        return ConfirmPreview.fromJson(res.data!);
      });

  @override
  Future<ConfirmPreview> confirmPreview(String id) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/payments/$id/confirm-preview');
        return ConfirmPreview.fromJson(res.data!);
      });

  @override
  Future<void> confirmPayment(String id, ConfirmPreview shown) =>
      _run(() => _dio.post<void>('$_base/payments/$id/confirm', data: shown.body));

  @override
  Future<void> rejectPayment(String id, String note) =>
      _run(() => _dio.post<void>('$_base/payments/$id/reject', data: {'note': note}));

  @override
  Future<Uint8List> receipt(String id) => _run(() async {
        final res = await _dio.get<List<int>>(
          '$_base/payments/$id/receipt',
          options: Options(responseType: ResponseType.bytes),
        );
        return Uint8List.fromList(res.data!);
      });
}

final billingRepositoryProvider =
    Provider<BillingRepository>((ref) => DioBillingRepository(ref.watch(apiClientProvider).dio));

final adminBillsProvider =
    FutureProvider.autoDispose<List<Bill>>((ref) => ref.watch(billingRepositoryProvider).bills());
final writeOffsProvider =
    FutureProvider.autoDispose<List<BillWriteOff>>((ref) => ref.watch(billingRepositoryProvider).writeOffs());
final flaggedPaymentsProvider =
    FutureProvider.autoDispose<List<Payment>>((ref) => ref.watch(billingRepositoryProvider).flaggedPayments());
final submittedPaymentsProvider =
    FutureProvider.autoDispose<List<SubmittedPayment>>((ref) => ref.watch(billingRepositoryProvider).submittedPayments());
final adminPaymentsProvider =
    FutureProvider.autoDispose<List<Payment>>((ref) => ref.watch(billingRepositoryProvider).payments());
