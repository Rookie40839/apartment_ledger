import 'package:dio/dio.dart';

/// A failure from the backend or the network, with text safe to show a user.
class ApiError implements Exception {
  const ApiError(this.message, {this.status, this.code});

  final String message;
  final int? status;

  /// The server's machine-readable reason, when it sends one (for example
  /// ACCOUNT_PENDING_APPROVAL or ACCOUNT_REJECTED on a refused sign-in).
  final String? code;

  static const accountPendingApproval = 'ACCOUNT_PENDING_APPROVAL';
  static const accountRejected = 'ACCOUNT_REJECTED';

  /// Bills were refused because the society has saved no UPI ID or bank account.
  static const paymentDetailsMissing = 'PAYMENT_DETAILS_MISSING';

  /// The bills would be past due as soon as they are made; the server wants a confirmation.
  static const billsPastDue = 'BILLS_PAST_DUE';

  /// True when sign-in was refused because the account waits for approval or was rejected.
  bool get isAccountStatus => code == accountPendingApproval || code == accountRejected;

  factory ApiError.fromDio(DioException e) {
    final status = e.response?.statusCode;
    final data = e.response?.data;
    if (data is Map) {
      final rawCode = data['code'];
      final code = rawCode is String && rawCode.isNotEmpty ? rawCode : null;
      final errors = data['errors'];
      if (errors is Map && errors.isNotEmpty) {
        return ApiError(errors.values.first.toString(), status: status, code: code);
      }
      final message = data['message'];
      if (message is String && message.isNotEmpty) {
        return ApiError(message, status: status, code: code);
      }
      if (code != null && status == 403) {
        return ApiError("You don't have permission to do that.", status: status, code: code);
      }
    }
    switch (e.type) {
      case DioExceptionType.connectionError:
        return const ApiError("Can't reach the server. Check your internet connection and the server address.");
      case DioExceptionType.connectionTimeout:
      case DioExceptionType.sendTimeout:
      case DioExceptionType.receiveTimeout:
        return const ApiError('The server took too long to respond. Please try again.');
      default:
        break;
    }
    if (status == 401) return const ApiError('Please sign in again.', status: 401);
    if (status == 403) return const ApiError("You don't have permission to do that.", status: 403);
    if (status == 429) return const ApiError('Too many attempts. Please wait a few minutes.', status: 429);
    if (status != null && status >= 500) {
      return ApiError('The server had a problem. Please try again.', status: status);
    }
    return ApiError('Something went wrong. Please try again.', status: status);
  }

  @override
  String toString() => message;
}
