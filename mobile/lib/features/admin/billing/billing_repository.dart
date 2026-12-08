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

abstract class BillingRepository {
  Future<List<Bill>> bills();
  Future<List<Payment>> payments();
  Future<GenerateResult> generate({required String billingMonth, String? description});
  Future<void> voidBill(String billId, String reason);
  Future<void> waiveLateFee(String billId, String reason);
  Future<void> recordOffline({
    required String billId,
    required int amountPaise,
    required String method,
    required String paymentDate,
    String? referenceId,
    String? notes,
  });
  Future<Uint8List> receipt(String paymentId);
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
  Future<GenerateResult> generate({required String billingMonth, String? description}) => _run(() async {
        final res = await _dio.post<Map<String, dynamic>>('$_base/bills/generate', data: {
          'billingMonth': billingMonth,
          'description': description,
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
  Future<void> recordOffline({
    required String billId,
    required int amountPaise,
    required String method,
    required String paymentDate,
    String? referenceId,
    String? notes,
  }) =>
      _run(() => _dio.post<void>('$_base/payments/offline', data: {
            'billId': billId,
            'amountPaise': amountPaise,
            'paymentMethod': method,
            'paymentDate': paymentDate,
            'referenceId': referenceId,
            'notes': notes,
          }));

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
final adminPaymentsProvider =
    FutureProvider.autoDispose<List<Payment>>((ref) => ref.watch(billingRepositoryProvider).payments());
