import 'dart:convert';
import 'dart:io';

import 'package:apartment_ledger/core/theme.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

/// docs/design/tokens.json is the single source of the design values (DS1); the web reads it too.
/// This keeps mobile/lib/core/theme.dart and the bundled fonts in step with it.
Map<String, dynamic> _tokens() =>
    jsonDecode(File('../docs/design/tokens.json').readAsStringSync()) as Map<String, dynamic>;

String _hex(Color c) =>
    '#${(c.toARGB32() & 0xFFFFFF).toRadixString(16).padLeft(6, '0').toUpperCase()}';

void main() {
  final tokens = _tokens();

  test('every token colour has the same value in AppColors', () {
    const app = <String, Color>{
      'forest': AppColors.forest,
      'forestDark': AppColors.forestDark,
      'ink': AppColors.ink,
      'action': AppColors.action,
      'actionSoft': AppColors.actionSoft,
      'overdue': AppColors.overdue,
      'overdueEnd': AppColors.overdueEnd,
      'danger': AppColors.danger,
      'dangerSoft': AppColors.dangerSoft,
      'warning': AppColors.warning,
      'warningSoft': AppColors.warningSoft,
      'page': AppColors.page,
      'surface': AppColors.surface,
      'border': AppColors.border,
      'text': AppColors.text,
      'textMuted': AppColors.textMuted,
      'textHint': AppColors.textHint,
    };
    final colors = (tokens['color'] as Map).cast<String, String>();
    expect(colors.keys.toSet(), app.keys.toSet(), reason: 'a colour was added on one side only');
    for (final e in colors.entries) {
      expect(_hex(app[e.key]!), e.value.toUpperCase(), reason: e.key);
    }
  });

  test('radii and sizes match', () {
    final r = tokens['radius'] as Map<String, dynamic>;
    expect(AppRadii.card, r['card']);
    expect(AppRadii.button, r['button']);
    expect(AppRadii.input, r['input']);
    expect(AppRadii.dialog, r['dialog']);
    expect(AppRadii.pill, r['pill']);
    final s = tokens['size'] as Map<String, dynamic>;
    expect(AppSizes.buttonHeight, s['buttonHeight']);
    expect(AppSizes.topBarHeight, s['topBarHeight']);
    expect(AppSizes.navBarHeight, s['navBarHeight']);
  });

  test('font families and the eyebrow style match, and the fonts are bundled', () {
    final f = tokens['font'] as Map<String, dynamic>;
    expect(AppFonts.sans, (f['sans'] as Map)['flutterFamily']);
    expect(AppFonts.mono, (f['mono'] as Map)['flutterFamily']);
    final eyebrow = (tokens['type'] as Map)['eyebrow'] as Map<String, dynamic>;
    expect(kMonoLabel.fontFamily, AppFonts.mono);
    expect(kMonoLabel.fontSize, eyebrow['size']);
    expect(kMonoLabel.letterSpacing, eyebrow['letterSpacing']);
    expect(kMonoLabel.fontWeight!.value, eyebrow['weight']);

    final pubspec = File('pubspec.yaml').readAsStringSync();
    for (final family in [AppFonts.sans, AppFonts.mono]) {
      expect(pubspec, contains('family: $family'), reason: family);
    }
    for (final file in Directory('assets/fonts').listSync().whereType<File>().where((x) => x.path.endsWith('.ttf'))) {
      expect(pubspec, contains('assets/fonts/${file.uri.pathSegments.last}'), reason: 'unlisted font ${file.path}');
    }
    expect(File('assets/fonts/DMSans-OFL.txt').existsSync(), isTrue);
    expect(File('assets/fonts/DMMono-OFL.txt').existsSync(), isTrue);
  });

  test('component text styles carry the brand font (a style that replaces the default loses it)', () {
    final t = buildTheme();
    final styles = <String, TextStyle?>{
      'filled button': t.filledButtonTheme.style!.textStyle!.resolve({}),
      'outlined button': t.outlinedButtonTheme.style!.textStyle!.resolve({}),
      'text button': t.textButtonTheme.style!.textStyle!.resolve({}),
      'chip': t.chipTheme.labelStyle,
      'chip selected': t.chipTheme.secondaryLabelStyle,
      'nav label': t.navigationBarTheme.labelTextStyle!.resolve({}),
      'nav label selected': t.navigationBarTheme.labelTextStyle!.resolve({WidgetState.selected}),
      'tab': t.tabBarTheme.labelStyle,
      'tab unselected': t.tabBarTheme.unselectedLabelStyle,
      'app bar title': t.appBarTheme.titleTextStyle,
    };
    for (final e in styles.entries) {
      expect(e.value?.fontFamily, AppFonts.sans, reason: e.key);
    }
  });

  test('the theme uses the tokens', () {
    final t = buildTheme();
    expect(t.scaffoldBackgroundColor, AppColors.page);
    expect(t.textTheme.bodyMedium!.fontFamily, AppFonts.sans);
    final card = t.cardTheme.shape! as RoundedRectangleBorder;
    expect(card.borderRadius, const BorderRadius.all(Radius.circular(AppRadii.card)));
    expect(t.filledButtonTheme.style!.minimumSize!.resolve({})!.height, AppSizes.buttonHeight);
  });
}
