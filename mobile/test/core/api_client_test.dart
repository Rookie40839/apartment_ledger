import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:apartment_ledger/core/api_client.dart';
import 'package:apartment_ledger/core/api_config.dart';
import 'package:apartment_ledger/core/token_store.dart';

import '../helpers/fake_adapter.dart';

const _old = Tokens(access: 'old', refresh: 'r-old', role: 'RESIDENT', userType: 'RESIDENT');
const _newJson =
    '{"accessToken":"new","refreshToken":"r-new","role":"RESIDENT","userType":"RESIDENT","societyId":null}';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => SharedPreferences.setMockInitialValues({}));

  late MemoryTokenStore store;
  late int expired;

  ApiClient build(FakeAdapter adapter) {
    store = MemoryTokenStore(_old);
    expired = 0;
    return ApiClient(
      tokenStore: store,
      config: ApiConfig(),
      onSessionExpired: () => expired++,
      adapter: adapter,
    );
  }

  FakeResponse api(RequestOptions o, {FakeResponse Function()? refresh}) {
    if (o.path == '/auth/refresh') return refresh != null ? refresh() : FakeResponse(200, _newJson);
    return o.headers['Authorization'] == 'Bearer old' ? FakeResponse(401) : FakeResponse(200, '{"ok":true}');
  }

  test('401 then successful refresh retries the request once', () async {
    final adapter = FakeAdapter((o) => api(o));
    final client = build(adapter);

    final res = await client.dio.get<dynamic>('/bills');

    expect(res.statusCode, 200);
    expect(adapter.count('/auth/refresh'), 1);
    expect(adapter.count('/bills'), 2);
    expect((await store.read())!.access, 'new');
    expect(expired, 0);
  });

  test('three concurrent 401s trigger exactly one refresh', () async {
    final adapter = FakeAdapter((o) async {
      if (o.path == '/auth/refresh') await Future<void>.delayed(const Duration(milliseconds: 30));
      return api(o);
    });
    final client = build(adapter);

    final results = await Future.wait([
      client.dio.get<dynamic>('/a'),
      client.dio.get<dynamic>('/b'),
      client.dio.get<dynamic>('/c'),
    ]);

    expect(results.map((r) => r.statusCode), [200, 200, 200]);
    expect(adapter.count('/auth/refresh'), 1);
  });

  test('a rejected refresh clears the session and signs out once', () async {
    final adapter = FakeAdapter((o) => api(o, refresh: () => FakeResponse(401)));
    final client = build(adapter);

    await expectLater(client.dio.get<dynamic>('/bills'), throwsA(isA<DioException>()));

    expect(await store.read(), isNull);
    expect(expired, 1);
  });

  // The server answers a refresh for a deactivated account with 403 (not 401), and a malformed
  // or unknown token with 400. Both mean the session is over, exactly like a 401.
  for (final status in [403, 400]) {
    test('a refresh rejected with $status signs out like a 401', () async {
      final adapter = FakeAdapter((o) => api(o, refresh: () => FakeResponse(status, '{"message":"Account is inactive"}')));
      final client = build(adapter);

      await expectLater(client.dio.get<dynamic>('/bills'), throwsA(isA<DioException>()));

      expect(await store.read(), isNull);
      expect(expired, 1);
      expect(adapter.count('/bills'), 1, reason: 'the original request is not retried');
    });
  }

  test('login is never retried or refreshed', () async {
    final adapter = FakeAdapter((o) => FakeResponse(401, '{"message":"Invalid credentials"}'));
    final client = build(adapter);

    await expectLater(
      client.dio.post<dynamic>('/auth/login', data: {}, options: ApiClient.noAuth),
      throwsA(isA<DioException>()),
    );

    expect(adapter.count('/auth/refresh'), 0);
    expect(adapter.count('/auth/login'), 1);
    expect(expired, 0);
    expect(await store.read(), isNotNull);
  });

  test('being offline during refresh does not sign the user out', () async {
    final adapter = FakeAdapter((o) => api(o, refresh: () => FakeResponse.offline()));
    final client = build(adapter);

    await expectLater(client.dio.get<dynamic>('/bills'), throwsA(isA<DioException>()));

    expect(await store.read(), isNotNull);
    expect(expired, 0);
  });

  test('a rate-limited refresh (429) does not sign the user out', () async {
    final adapter = FakeAdapter((o) => api(o, refresh: () => FakeResponse(429)));
    final client = build(adapter);

    await expectLater(client.dio.get<dynamic>('/bills'), throwsA(isA<DioException>()));

    expect(await store.read(), isNotNull);
    expect(expired, 0);
  });
}
