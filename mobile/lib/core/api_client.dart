import 'dart:async';

import 'package:dio/dio.dart';

import 'api_config.dart';
import 'token_store.dart';

enum _RefreshOutcome { refreshed, rejected, unavailable }

/// Dio wrapper that signs requests and renews an expired access token.
///
/// - Many requests failing with 401 at once cause exactly one refresh call.
/// - A refresh the server rejects (400/401/403) clears the session and calls
///   [onSessionExpired]. Being offline or rate limited does not sign anyone out.
/// - Login and refresh calls are never retried: pass [ApiClient.noAuth].
class ApiClient {
  ApiClient({
    required TokenStore tokenStore,
    required ApiConfig config,
    required void Function() onSessionExpired,
    HttpClientAdapter? adapter,
  })  : _tokens = tokenStore,
        _config = config,
        _onSessionExpired = onSessionExpired,
        dio = Dio(_options()),
        _plain = Dio(_options()) {
    if (adapter != null) {
      dio.httpClientAdapter = adapter;
      _plain.httpClientAdapter = adapter;
    }
    dio.interceptors.add(InterceptorsWrapper(onRequest: _onRequest, onError: _onError));
  }

  /// Use on calls that must not carry or renew a token (login, OTP, registration).
  static final Options noAuth = Options(extra: {'noAuth': true});

  final Dio dio;
  final Dio _plain; // no interceptors: used for /auth/refresh so it cannot recurse
  final TokenStore _tokens;
  final ApiConfig _config;
  final void Function() _onSessionExpired;
  Future<_RefreshOutcome>? _inFlight;

  static BaseOptions _options() => BaseOptions(
        connectTimeout: const Duration(seconds: 15),
        sendTimeout: const Duration(seconds: 30),
        receiveTimeout: const Duration(seconds: 30),
      );

  Future<void> _onRequest(RequestOptions o, RequestInterceptorHandler handler) async {
    o.baseUrl = await _config.baseUrl();
    if (o.extra['noAuth'] != true) {
      final t = await _tokens.read();
      if (t != null) o.headers['Authorization'] = 'Bearer ${t.access}';
    }
    handler.next(o);
  }

  Future<void> _onError(DioException e, ErrorInterceptorHandler handler) async {
    final o = e.requestOptions;
    final unauthorized = e.response?.statusCode == 401;
    if (!unauthorized || o.extra['noAuth'] == true || o.extra['retried'] == true) {
      return handler.next(e);
    }
    final current = await _tokens.read();
    if (current == null) return handler.next(e);

    // Another request may already have renewed the token while this one was in flight.
    if (o.headers['Authorization'] != 'Bearer ${current.access}') {
      return _retry(o, handler);
    }

    final outcome = await (_inFlight ??= _refresh().whenComplete(() => _inFlight = null));
    if (outcome == _RefreshOutcome.refreshed) return _retry(o, handler);
    handler.next(e);
  }

  Future<void> _retry(RequestOptions o, ErrorInterceptorHandler handler) async {
    try {
      final response = await dio.fetch<dynamic>(o.copyWith(extra: {...o.extra, 'retried': true}));
      handler.resolve(response);
    } on DioException catch (err) {
      handler.next(err);
    }
  }

  Future<_RefreshOutcome> _refresh() async {
    final current = await _tokens.read();
    if (current == null) return _RefreshOutcome.rejected;
    try {
      _plain.options.baseUrl = await _config.baseUrl();
      final res = await _plain.post<Map<String, dynamic>>(
        '/auth/refresh',
        data: {'refreshToken': current.refresh},
      );
      final body = res.data;
      if (body == null) return _RefreshOutcome.unavailable;
      await _tokens.save(Tokens.fromJson(body));
      return _RefreshOutcome.refreshed;
    } on DioException catch (e) {
      final s = e.response?.statusCode;
      if (s == 400 || s == 401 || s == 403) {
        await _tokens.clear();
        _onSessionExpired();
        return _RefreshOutcome.rejected;
      }
      return _RefreshOutcome.unavailable;
    }
  }
}
