import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/api_error.dart';

DioException _bad(int status, Object? data) {
  final req = RequestOptions(path: '/x');
  return DioException.badResponse(
    statusCode: status,
    requestOptions: req,
    response: Response(requestOptions: req, statusCode: status, data: data),
  );
}

void main() {
  test('uses the server message when there is one', () {
    final e = ApiError.fromDio(_bad(429, {'status': 429, 'message': 'Too many attempts. Please try again in 5 minute(s).'}));
    expect(e.message, contains('Too many attempts'));
    expect(e.status, 429);
  });

  test('keeps the account status code from a refused sign-in', () {
    final e = ApiError.fromDio(_bad(403, {'message': 'Your account is waiting for approval', 'code': 'ACCOUNT_PENDING_APPROVAL'}));
    expect(e.code, ApiError.accountPendingApproval);
    expect(e.isAccountStatus, isTrue);
    expect(ApiError.fromDio(_bad(403, {'message': 'Forbidden'})).isAccountStatus, isFalse);
  });

  test('uses the first validation error', () {
    final e = ApiError.fromDio(_bad(400, {'message': 'Validation failed', 'errors': {'newPassword': 'size must be at least 8'}}));
    expect(e.message, 'size must be at least 8');
  });

  test('offline gives a readable message', () {
    final e = ApiError.fromDio(DioException.connectionError(requestOptions: RequestOptions(path: '/x'), reason: 'x'));
    expect(e.message, contains("Can't reach the server"));
  });

  test('plain statuses without a body', () {
    expect(ApiError.fromDio(_bad(401, null)).message, 'Please sign in again.');
    expect(ApiError.fromDio(_bad(403, null)).message, contains('permission'));
    expect(ApiError.fromDio(_bad(500, null)).message, contains('server had a problem'));
  });
}
