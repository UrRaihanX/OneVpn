import 'package:flutter/material.dart';

/// OneVPN's visual language: midnight graphite, signal mint and restrained
/// electric cyan. Keep color decisions centralized so every surface agrees.
class OneVpnColors {
  static const Color bgDark = Color(0xFF080D13);
  static const Color surface = Color(0xFF111A23);
  static const Color surfaceLight = Color(0xFF182631);
  static const Color border = Color(0xFF263744);
  static const Color cyan = Color(0xFF5DE4D0);
  static const Color blue = Color(0xFF39A8C7);
  static const Color emerald = Color(0xFF55D6A2);
  static const Color amber = Color(0xFFFFC46B);
  static const Color rose = Color(0xFFFF7777);
  static const Color textPrimary = Color(0xFFF2F7F8);
  static const Color textSecondary = Color(0xFFA1B1BB);
  static const Color textMuted = Color(0xFF687985);
  static const Color canvas = Color(0xFF0B1219);
}

class OneVpnTheme {
  static ThemeData get dark => ThemeData(
    brightness: Brightness.dark,
    useMaterial3: true,
    scaffoldBackgroundColor: OneVpnColors.bgDark,
    colorScheme: const ColorScheme.dark(
      primary: OneVpnColors.cyan,
      secondary: OneVpnColors.blue,
      surface: OneVpnColors.surface,
      error: OneVpnColors.rose,
    ),
    appBarTheme: const AppBarTheme(
      backgroundColor: OneVpnColors.bgDark,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: TextStyle(
        color: OneVpnColors.textPrimary, fontSize: 21,
        fontWeight: FontWeight.w800, letterSpacing: -0.5,
      ),
      iconTheme: IconThemeData(color: OneVpnColors.textPrimary),
    ),
    textTheme: const TextTheme(
      headlineLarge: TextStyle(color: OneVpnColors.textPrimary, fontSize: 32, fontWeight: FontWeight.w800, letterSpacing: -1.2),
      headlineMedium: TextStyle(color: OneVpnColors.textPrimary, fontSize: 25, fontWeight: FontWeight.w800, letterSpacing: -0.7),
      titleLarge: TextStyle(color: OneVpnColors.textPrimary, fontSize: 18, fontWeight: FontWeight.w700),
      bodyLarge: TextStyle(color: OneVpnColors.textPrimary, fontSize: 15),
      bodyMedium: TextStyle(color: OneVpnColors.textSecondary, fontSize: 13),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true, fillColor: OneVpnColors.surface,
      hintStyle: const TextStyle(color: OneVpnColors.textMuted),
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
      border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: const BorderSide(color: OneVpnColors.border)),
      enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: const BorderSide(color: OneVpnColors.border)),
      focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: const BorderSide(color: OneVpnColors.cyan, width: 1.4)),
    ),
    snackBarTheme: SnackBarThemeData(
      backgroundColor: OneVpnColors.surfaceLight,
      contentTextStyle: const TextStyle(color: OneVpnColors.textPrimary),
      behavior: SnackBarBehavior.floating,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
    ),
    dividerColor: OneVpnColors.border,
  );
}
