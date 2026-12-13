import 'package:dio/dio.dart';

/// A failure from the backend or the network, with text safe to show a user.
class ApiError implements Exception {
  const ApiError(this.message, {this.status});

  final String message;
  final int? status;

  factory ApiError.fromDio(DioException e) {
    final status = e.response?.statusCode;
    final data = e.response?.data;
    if (data is Map) {
      final errors = data['errors'];
      if (errors is Map && errors.isNotEmpty) {
        return ApiError(errors.values.first.toString(), status: status);
      }
      final message = data['message'];
      if (message is String && message.isNotEmpty) {
        return ApiError(message, status: status);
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
