import 'package:flutter/material.dart';

/// OneVPN design system.
///
/// Identity: an instrument panel, not a dashboard. Near-black graphite,
/// a single "signal" accent, monospaced numerals, hairline rules instead of
/// stacked cards, small radii, and motion only where it carries meaning
/// (the tunnel dial).
///
/// Everything visual reads from [OvTokens] via `context.ov`, so light and
/// dark stay in lockstep.

const String kMonoFont = 'JetBrainsMono';

class OvSpace {
  static const double xs = 4;
  static const double sm = 8;
  static const double md = 12;
  static const double lg = 16;
  static const double xl = 24;
  static const double xxl = 32;

  /// Horizontal page gutter.
  static const double gutter = 20;

  /// Minimum touch target (Android guideline: 48dp).
  static const double touch = 48;
}

class OvRadius {
  static const double sm = 4;
  static const double md = 8;
  static const double lg = 14;

  static BorderRadius get smAll => BorderRadius.circular(sm);
  static BorderRadius get mdAll => BorderRadius.circular(md);
  static BorderRadius get lgAll => BorderRadius.circular(lg);
}

class OvMotion {
  static const Duration fast = Duration(milliseconds: 150);
  static const Duration base = Duration(milliseconds: 240);
  static const Duration slow = Duration(milliseconds: 420);
  static const Curve curve = Curves.easeOutCubic;
}

@immutable
class OvTokens extends ThemeExtension<OvTokens> {
  final Color bg;
  final Color surface;
  final Color raised;
  final Color line;
  final Color text;
  final Color textDim;
  final Color textFaint;

  /// Brand + "protected" state.
  final Color signal;
  final Color onSignal;

  /// "Working on it" / attention.
  final Color caution;

  /// Failure / exposed.
  final Color alert;

  const OvTokens({
    required this.bg,
    required this.surface,
    required this.raised,
    required this.line,
    required this.text,
    required this.textDim,
    required this.textFaint,
    required this.signal,
    required this.onSignal,
    required this.caution,
    required this.alert,
  });

  static const OvTokens dark = OvTokens(
    bg: Color(0xFF0A0D0C),
    surface: Color(0xFF111614),
    raised: Color(0xFF181F1C),
    line: Color(0xFF26302B),
    text: Color(0xFFE9EBE4),
    textDim: Color(0xFF9AA39C),
    textFaint: Color(0xFF7A847D),
    signal: Color(0xFFB8F04A),
    onSignal: Color(0xFF0A0D0C),
    caution: Color(0xFFF2B33D),
    alert: Color(0xFFFF6B57),
  );

  static const OvTokens light = OvTokens(
    bg: Color(0xFFF3F1EA),
    surface: Color(0xFFFBFAF6),
    raised: Color(0xFFFFFFFF),
    line: Color(0xFFD9D6CB),
    text: Color(0xFF15191A),
    textDim: Color(0xFF4D5650),
    textFaint: Color(0xFF5F6862),
    signal: Color(0xFF2F6B0A),
    onSignal: Color(0xFFF7F8F2),
    caution: Color(0xFF8A5A00),
    alert: Color(0xFFB3321F),
  );

  @override
  OvTokens copyWith({
    Color? bg,
    Color? surface,
    Color? raised,
    Color? line,
    Color? text,
    Color? textDim,
    Color? textFaint,
    Color? signal,
    Color? onSignal,
    Color? caution,
    Color? alert,
  }) {
    return OvTokens(
      bg: bg ?? this.bg,
      surface: surface ?? this.surface,
      raised: raised ?? this.raised,
      line: line ?? this.line,
      text: text ?? this.text,
      textDim: textDim ?? this.textDim,
      textFaint: textFaint ?? this.textFaint,
      signal: signal ?? this.signal,
      onSignal: onSignal ?? this.onSignal,
      caution: caution ?? this.caution,
      alert: alert ?? this.alert,
    );
  }

  @override
  OvTokens lerp(ThemeExtension<OvTokens>? other, double t) {
    if (other is! OvTokens) return this;
    return OvTokens(
      bg: Color.lerp(bg, other.bg, t)!,
      surface: Color.lerp(surface, other.surface, t)!,
      raised: Color.lerp(raised, other.raised, t)!,
      line: Color.lerp(line, other.line, t)!,
      text: Color.lerp(text, other.text, t)!,
      textDim: Color.lerp(textDim, other.textDim, t)!,
      textFaint: Color.lerp(textFaint, other.textFaint, t)!,
      signal: Color.lerp(signal, other.signal, t)!,
      onSignal: Color.lerp(onSignal, other.onSignal, t)!,
      caution: Color.lerp(caution, other.caution, t)!,
      alert: Color.lerp(alert, other.alert, t)!,
    );
  }
}

extension OvContext on BuildContext {
  OvTokens get ov => Theme.of(this).extension<OvTokens>()!;
}

/// Typography scale. Body copy uses the platform sans; labels, numerals and
/// anything that is a *reading* uses JetBrains Mono.
class OvText {
  static TextStyle mono(
    Color color, {
    double size = 13,
    FontWeight weight = FontWeight.w400,
    double spacing = 0,
    double height = 1.3,
  }) {
    return TextStyle(
      fontFamily: kMonoFont,
      color: color,
      fontSize: size,
      fontWeight: weight,
      letterSpacing: spacing,
      height: height,
    );
  }

  static TextStyle sans(
    Color color, {
    double size = 15,
    FontWeight weight = FontWeight.w400,
    double height = 1.4,
  }) {
    return TextStyle(
      color: color,
      fontSize: size,
      fontWeight: weight,
      height: height,
    );
  }

  /// Small uppercase label (section headers, readout keys).
  static TextStyle label(Color color) =>
      mono(color, size: 11, weight: FontWeight.w500, spacing: 1.2);

  /// Big status word on the home screen.
  static TextStyle display(Color color) =>
      mono(color, size: 28, weight: FontWeight.w700, spacing: 1.5, height: 1.1);

  /// Session timer / large numerals.
  static TextStyle numeral(Color color) =>
      mono(color, size: 20, weight: FontWeight.w500, spacing: 1);
}

class OneVpnTheme {
  static ThemeData get dark => _build(OvTokens.dark, Brightness.dark);
  static ThemeData get light => _build(OvTokens.light, Brightness.light);

  static ThemeData _build(OvTokens t, Brightness b) {
    final scheme = ColorScheme(
      brightness: b,
      primary: t.signal,
      onPrimary: t.onSignal,
      secondary: t.caution,
      onSecondary: t.bg,
      error: t.alert,
      onError: t.bg,
      surface: t.surface,
      onSurface: t.text,
    );

    final inputBorder = OutlineInputBorder(
      borderRadius: OvRadius.mdAll,
      borderSide: BorderSide(color: t.line),
    );

    return ThemeData(
      useMaterial3: true,
      brightness: b,
      colorScheme: scheme,
      scaffoldBackgroundColor: t.bg,
      canvasColor: t.bg,
      dividerColor: t.line,
      splashFactory: InkRipple.splashFactory,
      extensions: <ThemeExtension<dynamic>>[t],
      textTheme: ThemeData(brightness: b).textTheme.apply(
            bodyColor: t.text,
            displayColor: t.text,
          ),
      appBarTheme: AppBarTheme(
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        foregroundColor: t.text,
      ),
      snackBarTheme: SnackBarThemeData(
        backgroundColor: t.raised,
        contentTextStyle: OvText.sans(t.text, size: 14),
        behavior: SnackBarBehavior.floating,
        shape: RoundedRectangleBorder(
          borderRadius: OvRadius.mdAll,
          side: BorderSide(color: t.line),
        ),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: t.surface,
        shape: RoundedRectangleBorder(
          borderRadius: OvRadius.lgAll,
          side: BorderSide(color: t.line),
        ),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: t.surface,
        modalBackgroundColor: t.surface,
        shape: RoundedRectangleBorder(
          borderRadius: const BorderRadius.vertical(
            top: Radius.circular(OvRadius.lg),
          ),
          side: BorderSide(color: t.line),
        ),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith(
          (s) => s.contains(WidgetState.selected) ? t.onSignal : t.textDim,
        ),
        trackColor: WidgetStateProperty.resolveWith(
          (s) => s.contains(WidgetState.selected) ? t.signal : t.raised,
        ),
        trackOutlineColor: WidgetStateProperty.resolveWith(
          (s) => s.contains(WidgetState.selected) ? t.signal : t.line,
        ),
      ),
      inputDecorationTheme: InputDecorationThemeData(
        filled: true,
        fillColor: t.surface,
        isDense: false,
        contentPadding:
            const EdgeInsets.symmetric(horizontal: OvSpace.lg, vertical: 14),
        labelStyle: OvText.sans(t.textDim, size: 14),
        hintStyle: OvText.sans(t.textFaint, size: 14),
        border: inputBorder,
        enabledBorder: inputBorder,
        focusedBorder: OutlineInputBorder(
          borderRadius: OvRadius.mdAll,
          borderSide: BorderSide(color: t.signal, width: 1.5),
        ),
        errorBorder: OutlineInputBorder(
          borderRadius: OvRadius.mdAll,
          borderSide: BorderSide(color: t.alert),
        ),
      ),
      textSelectionTheme: TextSelectionThemeData(cursorColor: t.signal),
      progressIndicatorTheme: ProgressIndicatorThemeData(color: t.signal),
    );
  }
}
