import 'package:flutter/material.dart';

/// Palette copied from frontend/src/index.css.
class AppColors {
  static const primary = Color(0xFF6366F1); // Deep Indigo
  static const primaryDark = Color(0xFF4338CA);
  static const accent = Color(0xFF10B981); // Emerald
  static const neutral50 = Color(0xFFFAFAF9);
  static const neutral200 = Color(0xFFE7E5E4);
  static const neutral500 = Color(0xFF78716C);
  static const neutral900 = Color(0xFF1C1917);
}

ThemeData buildTheme() {
  final scheme = ColorScheme.fromSeed(
    seedColor: AppColors.primary,
    primary: AppColors.primary,
    secondary: AppColors.accent,
    surface: Colors.white,
  );
  return ThemeData(
    useMaterial3: true,
    colorScheme: scheme,
    scaffoldBackgroundColor: AppColors.neutral50,
    appBarTheme: const AppBarTheme(
      backgroundColor: Colors.white,
      foregroundColor: AppColors.neutral900,
      elevation: 0,
    ),
    inputDecorationTheme: const InputDecorationTheme(border: OutlineInputBorder()),
  );
}
