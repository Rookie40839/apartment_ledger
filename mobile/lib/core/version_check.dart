import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:package_info_plus/package_info_plus.dart';

import 'api_client.dart';
import 'api_error.dart';
import 'json.dart';
import 'providers.dart';

/// Parses "MAJOR[.MINOR[.PATCH]]" with optional "+build" metadata, which is ignored.
/// Returns null for anything else, including pre-release tags such as "1.2.0-beta".
List<int>? parseVersion(String input) {
  var text = input.trim();
  final plus = text.indexOf('+');
  if (plus >= 0) text = text.substring(0, plus);
  final parts = text.split('.');
  if (parts.isEmpty || parts.length > 3) return null;
  final digits = RegExp(r'^\d+$');
  final numbers = <int>[];
  for (final p in parts) {
    if (!digits.hasMatch(p)) return null;
    numbers.add(int.parse(p));
  }
  while (numbers.length < 3) {
    numbers.add(0);
  }
  return numbers;
}

/// Negative when [a] is older than [b], zero when equal, positive when newer.
/// Null when either is not a version [parseVersion] accepts.
int? compareVersions(String a, String b) {
  final x = parseVersion(a);
  final y = parseVersion(b);
  if (x == null || y == null) return null;
  for (var i = 0; i < 3; i++) {
    if (x[i] != y[i]) return x[i].compareTo(y[i]);
  }
  return 0;
}

/// `GET /app/version-check` (AppVersionController): values from `app.version.*` config.
class VersionPolicy {
  const VersionPolicy({required this.minSupportedVersion, required this.latestVersion, required this.updateUrl});
  final String minSupportedVersion;
  final String latestVersion;
  final String updateUrl;

  factory VersionPolicy.fromJson(Map<String, dynamic> j) => VersionPolicy(
        minSupportedVersion: jsonStr(j, 'minSupportedVersion'),
        latestVersion: jsonStr(j, 'latestVersion'),
        updateUrl: jsonStr(j, 'updateUrl'),
      );
}

enum VersionStatus { ok, updateAvailable, updateRequired }

class VersionCheck {
  const VersionCheck(this.status, {this.updateUrl});
  final VersionStatus status;
  final String? updateUrl;

  static const ok = VersionCheck(VersionStatus.ok);

  /// Fails open: a version either side cannot parse never blocks or nags.
  factory VersionCheck.evaluate(String installed, VersionPolicy policy) {
    final vsMin = compareVersions(installed, policy.minSupportedVersion);
    if (vsMin != null && vsMin < 0) {
      return VersionCheck(VersionStatus.updateRequired, updateUrl: policy.updateUrl);
    }
    final vsLatest = compareVersions(installed, policy.latestVersion);
    if (vsLatest != null && vsLatest < 0) {
      return VersionCheck(VersionStatus.updateAvailable, updateUrl: policy.updateUrl);
    }
    return ok;
  }
}

/// The store link as a launchable address, or null when the server sent something unusable.
Uri? updateUri(String? url) {
  if (url == null) return null;
  final uri = Uri.tryParse(url.trim());
  if (uri == null) return null;
  if ((uri.scheme == 'https' || uri.scheme == 'http') && uri.host.isNotEmpty) return uri;
  if (uri.scheme == 'market') return uri;
  return null;
}

abstract class VersionRepository {
  Future<VersionPolicy> policy();
}

class DioVersionRepository implements VersionRepository {
  DioVersionRepository(this._client);
  final ApiClient _client;

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  @override
  Future<VersionPolicy> policy() => _run(() async {
        final res = await _client.dio.get<Map<String, dynamic>>('/app/version-check', options: ApiClient.noAuth);
        final data = res.data;
        if (data == null) throw const FormatException('Empty body');
        return VersionPolicy.fromJson(data);
      });
}

final versionRepositoryProvider =
    Provider<VersionRepository>((ref) => DioVersionRepository(ref.watch(apiClientProvider)));

/// The installed app's version name (pubspec `version` before the "+").
final installedVersionProvider =
    FutureProvider<String>((ref) async => (await PackageInfo.fromPlatform()).version);

/// How long the start-up check may hold the splash screen.
final versionCheckTimeoutProvider = Provider<Duration>((ref) => const Duration(seconds: 5));

/// Checked once per app start. Any failure (offline, timeout, bad response,
/// unreadable version) counts as [VersionCheck.ok] so the app is never blocked by it.
final versionCheckProvider = FutureProvider<VersionCheck>((ref) async {
  try {
    final timeout = ref.watch(versionCheckTimeoutProvider);
    final installed = await ref.watch(installedVersionProvider.future).timeout(timeout);
    final policy = await ref.watch(versionRepositoryProvider).policy().timeout(timeout);
    return VersionCheck.evaluate(installed, policy);
  } catch (_) {
    return VersionCheck.ok;
  }
});

/// Set when the user closes the "new version available" banner; lasts until the app restarts.
final updateBannerDismissedProvider = StateProvider<bool>((ref) => false);
