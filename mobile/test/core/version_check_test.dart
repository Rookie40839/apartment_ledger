import 'dart:async';

import 'package:apartment_ledger/core/api_client.dart';
import 'package:apartment_ledger/core/api_config.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/token_store.dart';
import 'package:apartment_ledger/core/version_check.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../helpers/fake_adapter.dart';

const _policyJson = '{"minSupportedVersion":"1.2.0","latestVersion":"1.4.0","updateUrl":"https://play.google.com/store/apps/details?id=x"}';

VersionPolicy _policy({String min = '1.2.0', String latest = '1.4.0'}) =>
    VersionPolicy(minSupportedVersion: min, latestVersion: latest, updateUrl: 'https://example.com/app');

class _Repo implements VersionRepository {
  _Repo(this._answer);
  final Future<VersionPolicy> Function() _answer;
  int calls = 0;

  @override
  Future<VersionPolicy> policy() {
    calls++;
    return _answer();
  }
}

Future<VersionCheck> _check({
  required VersionRepository repo,
  Future<String> Function()? installed,
  Duration timeout = const Duration(seconds: 5),
}) {
  final c = ProviderContainer(overrides: [
    versionRepositoryProvider.overrideWithValue(repo),
    installedVersionProvider.overrideWith((ref) => (installed ?? () async => '1.3.0')()),
    versionCheckTimeoutProvider.overrideWithValue(timeout),
  ]);
  addTearDown(c.dispose);
  return c.read(versionCheckProvider.future);
}

void main() {
  group('parseVersion', () {
    test('reads one to three numeric parts and pads with zeros', () {
      expect(parseVersion('1.10.3'), [1, 10, 3]);
      expect(parseVersion('2.1'), [2, 1, 0]);
      expect(parseVersion('3'), [3, 0, 0]);
      expect(parseVersion(' 1.0.0 '), [1, 0, 0]);
    });

    test('ignores build metadata', () {
      expect(parseVersion('1.2.3+45'), [1, 2, 3]);
      expect(parseVersion('1.2.3+build.7'), [1, 2, 3]);
    });

    test('rejects malformed strings', () {
      for (final bad in ['', ' ', 'abc', '1..2', '1.2.', '.1.2', '1.2.3.4', 'v1.2.3', '1.2.x', '1.2.3-beta', '-1.0.0', '+5']) {
        expect(parseVersion(bad), isNull, reason: bad);
      }
    });
  });

  group('compareVersions', () {
    test('compares numerically, not as text', () {
      expect(compareVersions('1.9.0', '1.10.0'), lessThan(0));
      expect(compareVersions('1.10.0', '1.9.0'), greaterThan(0));
      expect(compareVersions('2.0.0', '1.99.99'), greaterThan(0));
      expect(compareVersions('1.0.9', '1.0.10'), lessThan(0));
    });

    test('equal versions, padding and build metadata compare as equal', () {
      expect(compareVersions('1.2.0', '1.2.0'), 0);
      expect(compareVersions('1.2', '1.2.0'), 0);
      expect(compareVersions('1.2.0+7', '1.2.0+9'), 0);
    });

    test('is null when either side is malformed', () {
      expect(compareVersions('1.2.0', 'latest'), isNull);
      expect(compareVersions('', '1.0.0'), isNull);
    });
  });

  group('VersionPolicy.fromJson', () {
    test('reads the AppVersionController fields', () {
      final p = VersionPolicy.fromJson({'minSupportedVersion': '1.0.0', 'latestVersion': '1.1.0', 'updateUrl': 'https://x.y/z'});
      expect(p.minSupportedVersion, '1.0.0');
      expect(p.latestVersion, '1.1.0');
      expect(p.updateUrl, 'https://x.y/z');
    });

    test('a missing or non-string field throws', () {
      expect(() => VersionPolicy.fromJson({'latestVersion': '1.1.0', 'updateUrl': 'u'}), throwsFormatException);
      expect(() => VersionPolicy.fromJson({'minSupportedVersion': 1, 'latestVersion': '1.1.0', 'updateUrl': 'u'}),
          throwsFormatException);
    });
  });

  group('VersionCheck.evaluate', () {
    test('below the minimum is a required update and carries the link', () {
      final c = VersionCheck.evaluate('1.1.9', _policy());
      expect(c.status, VersionStatus.updateRequired);
      expect(c.updateUrl, 'https://example.com/app');
    });

    test('at or above the minimum but below latest is an optional update', () {
      expect(VersionCheck.evaluate('1.2.0', _policy()).status, VersionStatus.updateAvailable);
      expect(VersionCheck.evaluate('1.3.9+2', _policy()).status, VersionStatus.updateAvailable);
    });

    test('at or above latest is ok', () {
      expect(VersionCheck.evaluate('1.4.0', _policy()).status, VersionStatus.ok);
      expect(VersionCheck.evaluate('1.10.0', _policy(latest: '1.9.0')).status, VersionStatus.ok);
    });

    test('malformed versions on either side never block', () {
      expect(VersionCheck.evaluate('garbage', _policy()).status, VersionStatus.ok);
      expect(VersionCheck.evaluate('1.0.0', _policy(min: 'garbage', latest: 'garbage')).status, VersionStatus.ok);
      // A bad minimum still lets a valid "latest" show the banner.
      expect(VersionCheck.evaluate('1.0.0', _policy(min: 'garbage')).status, VersionStatus.updateAvailable);
    });
  });

  group('updateUri', () {
    test('accepts web and Play Store links', () {
      expect(updateUri('https://play.google.com/store/apps/details?id=x'), isNotNull);
      expect(updateUri('market://details?id=x'), isNotNull);
    });

    test('rejects missing or unusable links', () {
      for (final bad in [null, '', 'not a url', 'javascript:alert(1)', 'file:///sdcard/a.apk', 'https://']) {
        expect(updateUri(bad), isNull, reason: '$bad');
      }
    });
  });

  group('DioVersionRepository', () {
    TestWidgetsFlutterBinding.ensureInitialized();
    setUp(() => SharedPreferences.setMockInitialValues({}));

    ApiClient client(FakeAdapter a) => ApiClient(
          tokenStore: MemoryTokenStore(const Tokens(access: 'acc', refresh: 'ref', role: 'RESIDENT', userType: 'RESIDENT')),
          config: ApiConfig(),
          onSessionExpired: () {},
          adapter: a,
        );

    test('GETs /app/version-check without a bearer token', () async {
      final adapter = FakeAdapter((_) => FakeResponse(200, _policyJson));
      final p = await DioVersionRepository(client(adapter)).policy();
      expect(adapter.calls.single.method, 'GET');
      expect(adapter.calls.single.path, '/app/version-check');
      expect(adapter.calls.single.headers['Authorization'], isNull);
      expect(p.minSupportedVersion, '1.2.0');
      expect(p.latestVersion, '1.4.0');
    });

    test('server errors and bad bodies become ApiError', () async {
      await expectLater(DioVersionRepository(client(FakeAdapter((_) => FakeResponse(500)))).policy(),
          throwsA(isA<ApiError>()));
      await expectLater(DioVersionRepository(client(FakeAdapter((_) => FakeResponse(200, '{"latestVersion":"1"}')))).policy(),
          throwsA(isA<ApiError>()));
    });
  });

  group('versionCheckProvider fails open', () {
    test('a reachable server below the minimum blocks', () async {
      final c = await _check(repo: _Repo(() async => _policy()), installed: () async => '1.0.0');
      expect(c.status, VersionStatus.updateRequired);
    });

    test('a server error is ok', () async {
      final c = await _check(repo: _Repo(() => Future.error(const ApiError("Can't reach the server."))));
      expect(c.status, VersionStatus.ok);
    });

    test('a server that never answers is ok after the timeout', () async {
      final never = Completer<VersionPolicy>();
      final c = await _check(repo: _Repo(() => never.future), timeout: const Duration(milliseconds: 20));
      expect(c.status, VersionStatus.ok);
    });

    test('not knowing the installed version is ok and skips the request', () async {
      final repo = _Repo(() async => _policy(min: '99.0.0'));
      final c = await _check(repo: repo, installed: () => Future.error(StateError('no plugin')));
      expect(c.status, VersionStatus.ok);
      expect(repo.calls, 0);
    });

    test('an unexpected error inside the repository is ok', () async {
      final c = await _check(repo: _Repo(() => throw TypeError()));
      expect(c.status, VersionStatus.ok);
    });
  });
}
