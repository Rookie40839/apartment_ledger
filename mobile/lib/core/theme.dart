import 'package:material_ui/material_ui.dart';

import '../shared/motion.dart';

/// Palette sampled from the Canva "ApartmentLedger – Mobile app screens"
/// prototype (Dec 2026): pale sage page, white cards, deep forest-green
/// hero cards, a brighter green for primary actions and a maroon for
/// overdue states.
///
/// The original names (primary, accent, neutral*) are kept so existing
/// call sites keep compiling; they now point at the new palette.
class AppColors {
  // Brand greens.
  static const forest = Color(0xFF1F473A); // hero cards, active nav, logo tile
  static const forestDark = Color(0xFF14382C); // hero card gradient end
  static const ink = Color(0xFF10241D); // darkest green, welcome screen
  static const action = Color(0xFF1B8562); // primary buttons, success
  static const actionSoft = Color(0xFFE3EFE8); // selected nav pill, soft chips

  // Status.
  static const overdue = Color(0xFF4F1513); // "overdue, pay today" card
  static const overdueEnd = Color(0xFF6A2A20);
  static const danger = Color(0xFFB83A2E); // overdue amounts, errors
  static const dangerSoft = Color(0xFFFBE9E7);
  static const warning = Color(0xFFD9C27A); // progress against target
  static const warningSoft = Color(0xFFFFF4DA);

  // Neutrals.
  static const page = Color(0xFFEDF2EE); // scaffold background
  static const surface = Colors.white;
  static const border = Color(0xFFDFE5E1);
  static const text = Color(0xFF1A2622);
  static const textMuted = Color(0xFF626C66);
  static const textHint = Color(0xFF9AA59F);

  // Legacy names, remapped.
  static const primary = forest;
  static const primaryDark = forestDark;
  static const accent = action;
  static const neutral50 = page;
  static const neutral200 = border;
  static const neutral500 = textMuted;
  static const neutral900 = text;
}

/// Corner radii and fixed sizes from docs/design/tokens.json.
class AppRadii {
  static const double card = 16;
  static const double button = 12;
  static const double input = 10;
  static const double dialog = 20;
  static const double pill = 999;
}

/// The soft card shadow from the prototype, for decorated boxes that are not [Card]s.
class AppShadows {
  static const card = [
    BoxShadow(color: Color(0x1210241D), blurRadius: 16, offset: Offset(0, 6)),
    BoxShadow(color: Color(0x0A10241D), blurRadius: 2, offset: Offset(0, 1)),
  ];
  static const raised = [
    BoxShadow(color: Color(0x2610241D), blurRadius: 20, offset: Offset(0, 8)),
  ];
}

/// The white card of the prototype: 16 radius, faint border, soft shadow.
BoxDecoration cardDecoration({Color color = AppColors.surface, double radius = AppRadii.card}) => BoxDecoration(
      color: color,
      borderRadius: BorderRadius.circular(radius),
      border: Border.all(color: AppColors.border.withValues(alpha: 0.7)),
      boxShadow: AppShadows.card,
    );

class AppSizes {
  static const double buttonHeight = 48;
  static const double topBarHeight = 64;
  static const double navBarHeight = 68;
}

/// Bundled font families (assets/fonts, OFL-1.1).
class AppFonts {
  static const sans = 'DMSans';
  static const mono = 'DMMono';
}

/// Monospace style for codes and eyebrow labels ("RES-03 · RESIDENT",
/// "GRE000042"). The text itself is upper-cased by the widget that shows it.
const TextStyle kMonoLabel = TextStyle(
  fontFamily: AppFonts.mono,
  fontSize: 11,
  letterSpacing: 1.4,
  fontWeight: FontWeight.w500,
  color: AppColors.textMuted,
);

ThemeData buildTheme() {
  final scheme = ColorScheme.fromSeed(
    seedColor: AppColors.forest,
    primary: AppColors.forest,
    onPrimary: Colors.white,
    secondary: AppColors.action,
    onSecondary: Colors.white,
    error: AppColors.danger,
    surface: AppColors.surface,
    onSurface: AppColors.text,
    onSurfaceVariant: AppColors.textMuted,
    outline: AppColors.border,
    outlineVariant: AppColors.border,
  );

  final base = ThemeData(useMaterial3: true, colorScheme: scheme, fontFamily: AppFonts.sans);
  final text = base.textTheme.apply(bodyColor: AppColors.text, displayColor: AppColors.text).copyWith(
        headlineMedium: base.textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.w700, letterSpacing: -0.5),
        headlineSmall: base.textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w700, letterSpacing: -0.3),
        titleLarge: base.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w700),
        titleMedium: base.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w600),
      );

  const radius12 = BorderRadius.all(Radius.circular(AppRadii.button));
  const buttonShape = RoundedRectangleBorder(borderRadius: radius12);
  const buttonSize = Size(64, AppSizes.buttonHeight);
  OutlineInputBorder field(Color c, [double w = 1]) => OutlineInputBorder(
      borderRadius: const BorderRadius.all(Radius.circular(AppRadii.input)),
      borderSide: BorderSide(color: c, width: w));

  return base.copyWith(
    scaffoldBackgroundColor: AppColors.page,
    textTheme: text,
    appBarTheme: AppBarTheme(
      backgroundColor: AppColors.page,
      surfaceTintColor: Colors.transparent,
      foregroundColor: AppColors.text,
      elevation: 0,
      scrolledUnderElevation: 0,
      titleTextStyle: text.titleLarge?.copyWith(fontSize: 20),
    ),
    pageTransitionsTheme: const PageTransitionsTheme(builders: {
      TargetPlatform.android: FadeRiseTransitionsBuilder(),
      TargetPlatform.iOS: FadeRiseTransitionsBuilder(),
      TargetPlatform.linux: FadeRiseTransitionsBuilder(),
      TargetPlatform.macOS: FadeRiseTransitionsBuilder(),
      TargetPlatform.windows: FadeRiseTransitionsBuilder(),
      TargetPlatform.fuchsia: FadeRiseTransitionsBuilder(),
    }),
    // Cards float a little off the page, as in the prototype: a soft shadow and a faint border.
    cardTheme: const CardThemeData(
      color: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      shadowColor: Color(0x3310241D),
      elevation: 1.5,
      margin: EdgeInsets.symmetric(vertical: 6),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.all(Radius.circular(AppRadii.card)),
        side: BorderSide(color: AppColors.border),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        backgroundColor: AppColors.action,
        foregroundColor: Colors.white,
        minimumSize: buttonSize,
        shape: buttonShape,
        textStyle: const TextStyle(fontFamily: AppFonts.sans, fontWeight: FontWeight.w600, fontSize: 15),
      ),
    ),
    elevatedButtonTheme: ElevatedButtonThemeData(
      style: ElevatedButton.styleFrom(
        backgroundColor: AppColors.action,
        foregroundColor: Colors.white,
        elevation: 0,
        minimumSize: buttonSize,
        shape: buttonShape,
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        foregroundColor: AppColors.text,
        backgroundColor: AppColors.surface,
        minimumSize: buttonSize,
        shape: buttonShape,
        side: const BorderSide(color: AppColors.border),
        textStyle: const TextStyle(fontFamily: AppFonts.sans, fontWeight: FontWeight.w600),
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
          foregroundColor: AppColors.action,
          textStyle: const TextStyle(fontFamily: AppFonts.sans, fontWeight: FontWeight.w600)),
    ),
    floatingActionButtonTheme: const FloatingActionButtonThemeData(
      backgroundColor: AppColors.ink,
      foregroundColor: Colors.white,
      elevation: 2,
      shape: StadiumBorder(),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: AppColors.surface,
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
      labelStyle: const TextStyle(color: AppColors.textMuted),
      hintStyle: const TextStyle(color: AppColors.textHint),
      border: field(AppColors.border),
      enabledBorder: field(AppColors.border),
      focusedBorder: field(AppColors.action, 1.5),
      errorBorder: field(AppColors.danger),
      focusedErrorBorder: field(AppColors.danger, 1.5),
    ),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      height: AppSizes.navBarHeight,
      indicatorColor: AppColors.actionSoft,
      indicatorShape: const RoundedRectangleBorder(borderRadius: radius12),
      labelTextStyle: WidgetStateProperty.resolveWith(
        (s) => TextStyle(
          fontFamily: AppFonts.sans,
          fontSize: 11,
          fontWeight: s.contains(WidgetState.selected) ? FontWeight.w700 : FontWeight.w500,
          color: s.contains(WidgetState.selected) ? AppColors.forest : AppColors.textMuted,
        ),
      ),
      iconTheme: WidgetStateProperty.resolveWith(
        (s) =>
            IconThemeData(size: 22, color: s.contains(WidgetState.selected) ? AppColors.forest : AppColors.textMuted),
      ),
    ),
    chipTheme: base.chipTheme.copyWith(
      backgroundColor: AppColors.surface,
      selectedColor: AppColors.ink,
      secondarySelectedColor: AppColors.ink,
      checkmarkColor: Colors.white,
      side: const BorderSide(color: AppColors.border),
      shape: const StadiumBorder(),
      labelStyle: const TextStyle(fontFamily: AppFonts.sans, color: AppColors.text, fontWeight: FontWeight.w500),
      secondaryLabelStyle: const TextStyle(fontFamily: AppFonts.sans, color: Colors.white, fontWeight: FontWeight.w600),
    ),
    segmentedButtonTheme: SegmentedButtonThemeData(
      style: ButtonStyle(
        backgroundColor: WidgetStateProperty.resolveWith(
          (s) => s.contains(WidgetState.selected) ? AppColors.surface : AppColors.page,
        ),
        foregroundColor: const WidgetStatePropertyAll(AppColors.text),
        side: const WidgetStatePropertyAll(BorderSide(color: AppColors.border)),
        shape: const WidgetStatePropertyAll(buttonShape),
      ),
    ),
    tabBarTheme: const TabBarThemeData(
      labelColor: AppColors.text,
      unselectedLabelColor: AppColors.textMuted,
      indicatorColor: AppColors.forest,
      dividerColor: AppColors.border,
      labelStyle: TextStyle(fontFamily: AppFonts.sans, fontWeight: FontWeight.w700),
      unselectedLabelStyle: TextStyle(fontFamily: AppFonts.sans, fontWeight: FontWeight.w500),
    ),
    listTileTheme: const ListTileThemeData(iconColor: AppColors.forest, textColor: AppColors.text),
    dividerTheme: const DividerThemeData(color: AppColors.border, thickness: 1, space: 1),
    progressIndicatorTheme:
        const ProgressIndicatorThemeData(color: AppColors.action, linearTrackColor: AppColors.border),
    switchTheme: SwitchThemeData(
      thumbColor: const WidgetStatePropertyAll(Colors.white),
      trackColor: WidgetStateProperty.resolveWith(
        (s) => s.contains(WidgetState.selected) ? AppColors.action : AppColors.border,
      ),
      trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
    ),
    snackBarTheme: const SnackBarThemeData(
      backgroundColor: AppColors.ink,
      behavior: SnackBarBehavior.floating,
      shape: RoundedRectangleBorder(borderRadius: radius12),
    ),
    dialogTheme: const DialogThemeData(
      backgroundColor: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.all(Radius.circular(AppRadii.dialog))),
    ),
    bottomSheetTheme: const BottomSheetThemeData(
      backgroundColor: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(AppRadii.dialog))),
    ),
  );
}
