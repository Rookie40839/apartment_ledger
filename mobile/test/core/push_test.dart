import 'dart:async';

import 'package:apartment_ledger/core/push.dart';
import 'package:flutter_test/flutter_test.dart';

class _Gateway implements PushGateway {
  _Gateway({this.available = true, this.initialToken = 't1'});
  final bool available;
  final String? initialToken;
  final refreshes = StreamController<String>.broadcast();
  final messages = StreamController<Object?>.broadcast();
  bool deleted = false;

  @override
  Future<bool> start() async => available;
  @override
  Future<String?> token() async => initialToken;
  @override
  Stream<String> get tokenRefreshes => refreshes.stream;
  @override
  Stream<Object?> get foregroundMessages => messages.stream;
  @override
  Future<void> deleteToken() async => deleted = true;
}

class _Api implements PushApi {
  final registered = <String>[];
  final unregistered = <String>[];
  bool failing = false;

  @override
  Future<void> register(String token) async {
    if (failing) throw Exception('offline');
    registered.add(token);
  }

  @override
  Future<void> unregister(String token) async {
    if (failing) throw Exception('offline');
    unregistered.add(token);
  }
}

void main() {
  test('registers the phone token with the server on start', () async {
    final api = _Api();
    final r = PushRegistrar(gateway: _Gateway(), api: api);
    await r.start(onForegroundMessage: () {});
    expect(api.registered, ['t1']);
  });

  test('does nothing when push is unavailable (not configured or permission denied)', () async {
    final api = _Api();
    final r = PushRegistrar(gateway: _Gateway(available: false), api: api);
    await r.start(onForegroundMessage: () {});
    expect(api.registered, isEmpty);
  });

  test('re-registers when Firebase rotates the token', () async {
    final api = _Api();
    final g = _Gateway();
    final r = PushRegistrar(gateway: g, api: api);
    await r.start(onForegroundMessage: () {});
    g.refreshes.add('t2');
    await Future<void>.delayed(Duration.zero);
    expect(api.registered, ['t1', 't2']);
  });

  test('a foreground message calls back so the bell can refresh', () async {
    final g = _Gateway();
    var calls = 0;
    await PushRegistrar(gateway: g, api: _Api()).start(onForegroundMessage: () => calls++);
    g.messages.add('hello');
    await Future<void>.delayed(Duration.zero);
    expect(calls, 1);
  });

  test('stop un-registers the current token and discards it on the phone', () async {
    final api = _Api();
    final g = _Gateway();
    final r = PushRegistrar(gateway: g, api: api);
    await r.start(onForegroundMessage: () {});
    await r.stop();
    expect(api.unregistered, ['t1']);
    expect(g.deleted, isTrue);
  });

  test('stop skips the server call after account deletion', () async {
    final api = _Api();
    final g = _Gateway();
    final r = PushRegistrar(gateway: g, api: api);
    await r.start(onForegroundMessage: () {});
    await r.stop(tellServer: false);
    expect(api.unregistered, isEmpty);
    expect(g.deleted, isTrue);
  });

  test('server failures never throw out of start or stop', () async {
    final api = _Api()..failing = true;
    final r = PushRegistrar(gateway: _Gateway(), api: api);
    await r.start(onForegroundMessage: () {});
    await r.stop();
  });
}
