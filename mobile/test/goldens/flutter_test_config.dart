import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

/// Golden tests only (this file applies to test/goldens/ and below):
/// - loads the app's real fonts (Inter, JetBrains Mono, Material Icons) from the asset
///   manifest, so goldens show text instead of the test font's boxes;
/// - compares only on Linux, where CI runs and where the goldens are made. Text
///   anti-aliasing differs by a few percent between operating systems, so a golden made on
///   one OS would fail on another. Elsewhere the comparison is skipped (the widgets still
///   build and lay out), and --update-goldens is refused so Linux goldens are not replaced.
///
/// To refresh the goldens: a failing CI run uploads the rendered images as the
/// "golden-failures" artifact; copy each *_testImage.png over goldens/<name>.png.
Future<void> testExecutable(FutureOr<void> Function() testMain) async {
  TestWidgetsFlutterBinding.ensureInitialized();
  await _loadAppFonts();
  final current = goldenFileComparator;
  if (current is LocalFileComparator) {
    final testFile = Uri.parse('${current.basedir}golden_test.dart');
    goldenFileComparator = Platform.isLinux ? _TolerantComparator(testFile) : _OtherOsComparator(testFile);
  }
  await testMain();
}

Future<void> _loadAppFonts() async {
  final manifest = jsonDecode(await rootBundle.loadString('FontManifest.json')) as List<dynamic>;
  for (final entry in manifest.cast<Map<String, dynamic>>()) {
    final loader = FontLoader(entry['family'] as String);
    for (final font in (entry['fonts'] as List<dynamic>).cast<Map<String, dynamic>>()) {
      loader.addFont(rootBundle.load(font['asset'] as String));
    }
    await loader.load();
  }
}

class _TolerantComparator extends LocalFileComparator {
  _TolerantComparator(super.testFile);

  /// Share of pixels allowed to differ (0.005 = 0.5%), for small Flutter patch-release changes.
  static const tolerance = 0.005;

  @override
  Future<bool> compare(Uint8List imageBytes, Uri golden) async {
    final result = await GoldenFileComparator.compareLists(imageBytes, await getGoldenBytes(golden));
    if (result.passed || result.diffPercent <= tolerance) {
      result.dispose();
      return true;
    }
    final error = await generateFailureOutput(result, golden, basedir);
    result.dispose();
    throw FlutterError(error);
  }
}

class _OtherOsComparator extends LocalFileComparator {
  _OtherOsComparator(super.testFile);

  static bool _noted = false;

  @override
  Future<bool> compare(Uint8List imageBytes, Uri golden) async {
    if (!_noted) {
      _noted = true;
      debugPrint('Goldens are compared on Linux only (CI); skipped on ${Platform.operatingSystem}.');
    }
    return true;
  }

  @override
  Future<void> update(Uri golden, Uint8List imageBytes) async {
    throw FlutterError('Goldens are made on Linux so they match CI. Do not update them on '
        '${Platform.operatingSystem}: use the images from a failing CI run (see flutter_test_config.dart).');
  }
}
