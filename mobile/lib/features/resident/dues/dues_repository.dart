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
  final String status; // PENDING, PAID, PARTIALLY_PAID, OVERDUE, VOID
  final String? dueDate;
  final String? description;
  final String? aptCode; // flat code, set on admin lists

  int get outstandingPaise => totalPaise - amountPaidPaise;
  bool get isPaid => status == 'PAID' || (status != 'VOID' && totalPaise > 0 && amountPaidPaise >= totalPaise);
  bool get isPayable => !isPaid && status != 'VOID' && status != 'CANCELLED' && outstandingPaise > 0;

  factory Bill.fromJson(Map<String, dynamic> j) => Bill(
        id: jsonStr(j, 'id'),
        billingMonth: jsonStr(j, 'billingMonth'),
        baseAmountPaise: jsonInt(j, 'baseAmountPaise'),
        lateFeePaise: j['lateFeePaise'] is num ? (j['lateFeePaise'] as num).toInt() : 0,
        totalPaise: jsonInt(j, 'totalPaise'),
        amountPaidPaise: j['amountPaidPaise'] is num ? (j['amountPaidPaise'] as num).toInt() : 0,
        status: jsonStr(j, 'status'),
        dueDate: jsonStrOrNull(j, 'dueDate'),
        description: jsonStrOrNull(j, 'description'),
        aptCode: jsonStrOrNull(j, 'aptCode'),
      );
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
  });

  final String id;
  final String billId;
  final int amountPaise;
  final String status; // PENDING, CONFIRMED, FAILED, FLAGGED
  final String? paymentMethod;
  final String? paymentDate;
  final String? aptCode;
  final String? referenceId;
  final String? notes;

  bool get hasReceipt => status == 'CONFIRMED';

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

/// What the app needs to open Razorpay checkout. The key id comes from the
/// server so the app never hard-codes it.
class RazorpayOrder {
  const RazorpayOrder({
    required this.orderId,
    required this.keyId,
    required this.currency,
    required this.amount,
    this.name,
    this.description,
    this.prefillName,
    this.prefillEmail,
    this.prefillContact,
  });

  final String orderId;
  final String keyId;
  final String currency;
  final int amount; // paise
  final String? name;
  final String? description;
  final String? prefillName;
  final String? prefillEmail;
  final String? prefillContact;

  factory RazorpayOrder.fromJson(Map<String, dynamic> j) => RazorpayOrder(
        orderId: jsonStr(j, 'orderId'),
        keyId: jsonStr(j, 'keyId'),
        currency: jsonStr(j, 'currency'),
        amount: jsonInt(j, 'amount'),
        name: jsonStrOrNull(j, 'name'),
        description: jsonStrOrNull(j, 'description'),
        prefillName: jsonStrOrNull(j, 'prefillName'),
        prefillEmail: jsonStrOrNull(j, 'prefillEmail'),
        prefillContact: jsonStrOrNull(j, 'prefillContact'),
      );
}

abstract class DuesRepository {
  Future<List<Bill>> bills();
  Future<List<Payment>> payments();
  Future<List<LedgerEntry>> ledger();
  Future<RazorpayOrder> createOrder(String billId);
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
  Future<RazorpayOrder> createOrder(String billId) => _run(() async {
        final res = await _dio.post<Map<String, dynamic>>('$_base/payments/create-order', data: {'billId': billId});
        return RazorpayOrder.fromJson(res.data!);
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
final ledgerProvider =
    FutureProvider.autoDispose<List<LedgerEntry>>((ref) => ref.watch(duesRepositoryProvider).ledger());
