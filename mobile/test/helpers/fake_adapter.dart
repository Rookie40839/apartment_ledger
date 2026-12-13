import 'dart:async';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:apartment_ledger/core/token_store.dart';

class FakeResponse {
  FakeResponse(this.status, [this.body = '{}']) : offline = false;
  FakeResponse.offline()
      : status = 0,
        body = '',
        offline = true;
  final int status;
  final String body;
  final bool offline;
}

/// Answers Dio requests from a function instead of the network.
class FakeAdapter implements HttpClientAdapter {
  FakeAdapter(this.handler);

  final FutureOr<FakeResponse> Function(RequestOptions) handler;
  final List<RequestOptions> calls = [];

  int count(String path) => calls.where((c) => c.path == path).length;

  @override
  Future<ResponseBody> fetch(RequestOptions options, Stream<Uint8List>? requestStream, Future<void>? cancelFuture) async {
    calls.add(options);
    final r = await handler(options);
    if (r.offline) {
      throw DioException.connectionError(requestOptions: options, reason: 'offline');
    }
    return ResponseBody.fromString(
      r.body,
      r.status,
      headers: {Headers.contentTypeHeader: [Headers.jsonContentType]},
    );
  }

  @override
  void close({bool force = false}) {}
}

class MemoryTokenStore implements TokenStore {
  MemoryTokenStore([this.tokens]);
  Tokens? tokens;

  @override
  Future<Tokens?> read() async => tokens;
  @override
  Future<void> save(Tokens t) async => tokens = t;
  @override
  Future<void> clear() async => tokens = null;
}
