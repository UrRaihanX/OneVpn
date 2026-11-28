import 'package:flutter/material.dart';

class OneVpnColors {
  static const Color bgDark = Color(0xFF04091A);
  static const Color surface = Color(0xFF0C152C);
  static const Color surfaceLight = Color(0xFF13203F);
  static const Color border = Color(0xFF1E325C);

  static const Color cyan = Color(0xFF00E5FF);
  static const Color blue = Color(0xFF2563EB);
  static const Color emerald = Color(0xFF10B981);
  static const Color amber = Color(0xFFF59E0B);
  static const Color rose = Color(0xFFEF4444);

  static const Color textPrimary = Color(0xFFF8FAFC);
  static const Color textSecondary = Color(0xFF94A3B8);
  static const Color textMuted = Color(0xFF64748B);
}

class OneVpnTheme {
  static ThemeData get dark {
    return ThemeData(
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
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: false,
        titleTextStyle: TextStyle(
          color: OneVpnColors.textPrimary,
          fontSize: 20,
          fontWeight: FontWeight.w700,
          letterSpacing: 0.3,
        ),
        iconTheme: IconThemeData(color: OneVpnColors.textPrimary),
      ),
      snackBarTheme: SnackBarThemeData(
        backgroundColor: OneVpnColors.surfaceLight,
        contentTextStyle: const TextStyle(color: OneVpnColors.textPrimary),
        behavior: SnackBarBehavior.floating,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
      ),
    );
  }
}
