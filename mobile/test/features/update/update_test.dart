import 'dart:async';

import 'package:apartment_ledger/app.dart';
import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/core/version_check.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../helpers/fake_adapter.dart';

class _Repo implements VersionRepository {
  _Repo(this._answer);
  final Future<VersionPolicy> Function() _answer;

  @override
  Future<VersionPolicy> policy() => _answer();
}

VersionPolicy _policy({required String min, required String latest}) =>
    VersionPolicy(minSupportedVersion: min, latestVersion: latest, updateUrl: 'https://example.com/app');

/// The whole app, signed out, with the real version check fed by [repo] and installed version 1.0.0.
Widget _app(VersionRepository repo) => ProviderScope(
      overrides: [
        tokenStoreProvider.overrideWithValue(MemoryTokenStore()),
        versionRepositoryProvider.overrideWithValue(repo),
        installedVersionProvider.overrideWith((ref) async => '1.0.0'),
      ],
      child: const App(),
    );

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  testWidgets('below the minimum version the app shows only the update screen', (tester) async {
    await tester.pumpWidget(_app(_Repo(() async => _policy(min: '1.1.0', latest: '1.1.0'))));
    await tester.pumpAndSettle();
    expect(find.text('Update required'), findsOneWidget);
    expect(find.text('Update'), findsOneWidget);
    expect(find.text('Sign in to your society'), findsNothing);
  });

  testWidgets('a newer optional version shows a banner over login that can be dismissed', (tester) async {
    await tester.pumpWidget(_app(_Repo(() async => _policy(min: '1.0.0', latest: '1.2.0'))));
    await tester.pumpAndSettle();
    expect(find.text('Sign in to your society'), findsOneWidget);
    expect(find.text('A new version of ApartmentLedger is available.'), findsOneWidget);

    await tester.tap(find.text('Later'));
    await tester.pumpAndSettle();
    expect(find.text('A new version of ApartmentLedger is available.'), findsNothing);
    expect(find.text('Sign in to your society'), findsOneWidget);
  });

  testWidgets('an up-to-date app shows login with no banner', (tester) async {
    await tester.pumpWidget(_app(_Repo(() async => _policy(min: '1.0.0', latest: '1.0.0'))));
    await tester.pumpAndSettle();
    expect(find.text('Sign in to your society'), findsOneWidget);
    expect(find.text('A new version of ApartmentLedger is available.'), findsNothing);
  });

  testWidgets('an unreachable server does not block login', (tester) async {
    await tester.pumpWidget(_app(_Repo(() => Future.error(Exception('offline')))));
    await tester.pumpAndSettle();
    expect(find.text('Sign in to your society'), findsOneWidget);
    expect(find.text('Update required'), findsNothing);
  });

  testWidgets('a server that never answers holds the splash only until the timeout', (tester) async {
    final never = Completer<VersionPolicy>();
    await tester.pumpWidget(_app(_Repo(() => never.future)));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('Sign in to your society'), findsNothing);

    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
    expect(find.text('Sign in to your society'), findsOneWidget);
  });
}
