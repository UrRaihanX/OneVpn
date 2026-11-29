import 'dart:math' as math;
import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

enum DialPhase { idle, connecting, connected, failed }

/// The tunnel dial: a ring of 72 tick marks around a power mark.
///
/// * idle        – dark ticks, nothing lit
/// * connecting  – a lit head sweeps around with a fading tail
/// * connected   – ticks fill clockwise once, then hold solid
/// * failed      – ticks hold in the alert colour
///
/// Motion is state, not decoration; with "reduce motion" on, the dial paints
/// the final state of each phase with no animation.
class ConnectDial extends StatefulWidget {
  final DialPhase phase;
  final VoidCallback onTap;
  final String semanticLabel;
  final double size;

  const ConnectDial({
    super.key,
    required this.phase,
    required this.onTap,
    required this.semanticLabel,
    this.size = 236,
  });

  @override
  State<ConnectDial> createState() => _ConnectDialState();
}

class _ConnectDialState extends State<ConnectDial>
    with TickerProviderStateMixin {
  late final AnimationController _spin;
  late final AnimationController _fill;
  bool _reduceMotion = false;

  @override
  void initState() {
    super.initState();
    _spin = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1800),
    );
    _fill = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 700),
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _reduceMotion = MediaQuery.of(context).disableAnimations;
    _applyPhase(null);
  }

  @override
  void didUpdateWidget(ConnectDial old) {
    super.didUpdateWidget(old);
    if (old.phase != widget.phase) _applyPhase(old.phase);
  }

  void _applyPhase(DialPhase? previous) {
    final phase = widget.phase;

    if (phase == DialPhase.connecting && !_reduceMotion) {
      if (!_spin.isAnimating) _spin.repeat();
    } else {
      _spin.stop();
    }

    if (phase == DialPhase.connected) {
      if (_reduceMotion || previous == null) {
        _fill.value = 1;
      } else if (previous != DialPhase.connected) {
        _fill.forward(from: 0);
      }
    } else {
      _fill.value = 0;
    }
  }

  @override
  void dispose() {
    _spin.dispose();
    _fill.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Semantics(
      button: true,
      label: widget.semanticLabel,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: widget.onTap,
        child: RepaintBoundary(
          child: SizedBox(
            width: widget.size,
            height: widget.size,
            child: CustomPaint(
              painter: _DialPainter(
                phase: widget.phase,
                spin: _spin,
                fill: _fill,
                tokens: t,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _DialPainter extends CustomPainter {
  static const int _ticks = 72;

  final DialPhase phase;
  final Animation<double> spin;
  final Animation<double> fill;
  final OvTokens tokens;

  _DialPainter({
    required this.phase,
    required this.spin,
    required this.fill,
    required this.tokens,
  }) : super(repaint: Listenable.merge([spin, fill]));

  Color get _stateColor {
    switch (phase) {
      case DialPhase.connected:
        return tokens.signal;
      case DialPhase.connecting:
        return tokens.caution;
      case DialPhase.failed:
        return tokens.alert;
      case DialPhase.idle:
        return tokens.textDim;
    }
  }

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final outer = size.width / 2 - 2;

    final tickPaint = Paint()
      ..strokeCap = StrokeCap.butt
      ..style = PaintingStyle.stroke;

    final headPos = spin.value * _ticks;
    final filled = (fill.value * _ticks);

    for (var i = 0; i < _ticks; i++) {
      final major = i % 6 == 0;
      final angle = -math.pi / 2 + i * 2 * math.pi / _ticks;

      double lit = 0;
      switch (phase) {
        case DialPhase.idle:
          lit = 0;
        case DialPhase.connecting:
          final d = (headPos - i) % _ticks;
          lit = d < 20 ? 1 - d / 20 : 0;
        case DialPhase.connected:
          lit = i < filled ? 1 : 0;
        case DialPhase.failed:
          lit = 0.9;
      }

      final baseLen = major ? 16.0 : 9.0;
      final len = baseLen + (lit > 0 ? 5.0 * lit : 0);
      tickPaint
        ..strokeWidth = major ? 2.6 : 1.8
        ..color = Color.lerp(
          major ? tokens.textFaint : tokens.line,
          _stateColor,
          lit,
        )!;

      final p1 = c + Offset(math.cos(angle), math.sin(angle)) * outer;
      final p2 = c + Offset(math.cos(angle), math.sin(angle)) * (outer - len);
      canvas.drawLine(p1, p2, tickPaint);
    }

    // Inner hairline ring.
    canvas.drawCircle(
      c,
      outer - 34,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1
        ..color = Color.lerp(tokens.line, _stateColor,
            phase == DialPhase.idle ? 0 : 0.35)!,
    );

    _paintPower(canvas, c);
  }

  void _paintPower(Canvas canvas, Offset c) {
    const r = 24.0;
    final p = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 4
      ..strokeCap = StrokeCap.round
      ..color = phase == DialPhase.idle ? tokens.text : _stateColor;

    // Open ring, gap at the top.
    const gap = 0.62; // radians each side of the top
    canvas.drawArc(
      Rect.fromCircle(center: c, radius: r),
      -math.pi / 2 + gap,
      2 * math.pi - 2 * gap,
      false,
      p,
    );

    // Stem. While connected the stem shortens: the circuit is "closed".
    final stemTop = c.dy - r - 4;
    final stemBottom = phase == DialPhase.connected ? c.dy - r + 4 : c.dy - 4;
    canvas.drawLine(Offset(c.dx, stemTop), Offset(c.dx, stemBottom), p);
  }

  @override
  bool shouldRepaint(_DialPainter old) =>
      old.phase != phase || old.tokens != tokens;
}
