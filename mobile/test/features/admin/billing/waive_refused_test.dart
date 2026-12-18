import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/admin/billing/billing_repository.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import '../../../helpers/fake_adapter.dart';

/// F4: a waive refused because a payment is waiting carries the server's words to the screen (runWithToast shows
/// ApiError.message).
void main() {
  test('a refused waive keeps the server message and the 409', () async {
    const message = 'Confirm or reject the pending payment first, then waive the fee.';
    final adapter = FakeAdapter((_) => FakeResponse(409, '{"message":"$message"}'));
    final repo = DioBillingRepository(Dio()..httpClientAdapter = adapter);
    await expectLater(repo.waiveLateFee('b1', 'Paid late by mistake'),
        throwsA(isA<ApiError>().having((e) => e.message, 'message', message).having((e) => e.status, 'status', 409)));
    expect(adapter.calls.single.path, '/admin/accounting/bills/b1/waive-late-fee');
  });
}
