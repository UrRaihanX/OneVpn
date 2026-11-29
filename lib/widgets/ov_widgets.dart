import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

/// Shared building blocks. Kept in one file on purpose: they form one small
/// vocabulary (label, readout, button, segmented control, notice, empty state)
/// that every screen speaks.

// ---------------------------------------------------------------------------
// Page header + section label
// ---------------------------------------------------------------------------

class PageHeader extends StatelessWidget {
  final String title;
  final String? subtitle;
  final Widget? trailing;

  const PageHeader({
    super.key,
    required this.title,
    this.subtitle,
    this.trailing,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        OvSpace.gutter,
        OvSpace.lg,
        OvSpace.sm,
        OvSpace.sm,
      ),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Semantics(
                  header: true,
                  child: Text(
                    title,
                    style: OvText.mono(t.text,
                        size: 22, weight: FontWeight.w700, spacing: 0.5),
                  ),
                ),
                if (subtitle != null) ...[
                  const SizedBox(height: 2),
                  Text(subtitle!, style: OvText.sans(t.textDim, size: 13)),
                ],
              ],
            ),
          ),
          if (trailing != null) trailing!,
        ],
      ),
    );
  }
}

class SectionLabel extends StatelessWidget {
  final String text;
  final Widget? trailing;
  final EdgeInsetsGeometry padding;

  const SectionLabel(
    this.text, {
    super.key,
    this.trailing,
    this.padding = const EdgeInsets.fromLTRB(
      OvSpace.gutter,
      OvSpace.xl,
      OvSpace.gutter,
      OvSpace.sm,
    ),
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Padding(
      padding: padding,
      child: Row(
        children: [
          Expanded(
            child: Semantics(
              header: true,
              child: Text(text.toUpperCase(), style: OvText.label(t.textFaint)),
            ),
          ),
          if (trailing != null) trailing!,
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Readout: "KEY ........ value" with a hairline under it
// ---------------------------------------------------------------------------

class ReadoutRow extends StatelessWidget {
  final String label;
  final String value;
  final Color? valueColor;
  final Widget? trailing;
  final bool divider;
  final VoidCallback? onTap;

  const ReadoutRow({
    super.key,
    required this.label,
    required this.value,
    this.valueColor,
    this.trailing,
    this.divider = true,
    this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final row = Container(
      constraints: const BoxConstraints(minHeight: 48),
      padding: const EdgeInsets.symmetric(
        horizontal: OvSpace.gutter,
        vertical: OvSpace.sm,
      ),
      decoration: BoxDecoration(
        border: divider ? Border(bottom: BorderSide(color: t.line)) : null,
      ),
      child: Row(
        children: [
          Text(label.toUpperCase(), style: OvText.label(t.textFaint)),
          const SizedBox(width: OvSpace.lg),
          Expanded(
            child: Text(
              value,
              textAlign: TextAlign.end,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: OvText.mono(valueColor ?? t.text,
                  size: 14, weight: FontWeight.w500),
            ),
          ),
          if (trailing != null) ...[
            const SizedBox(width: OvSpace.sm),
            trailing!,
          ],
        ],
      ),
    );
    if (onTap == null) return row;
    return InkWell(onTap: onTap, child: row);
  }
}

// ---------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------

class OvButton extends StatelessWidget {
  final String label;
  final VoidCallback? onPressed;
  final IconData? icon;
  final bool primary;
  final bool loading;
  final bool expanded;
  final bool danger;

  const OvButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.icon,
    this.primary = true,
    this.loading = false,
    this.expanded = true,
    this.danger = false,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final accent = danger ? t.alert : t.signal;
    final fg = primary ? (danger ? t.bg : t.onSignal) : accent;
    final enabled = onPressed != null && !loading;

    final child = Row(
      mainAxisSize: MainAxisSize.min,
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        if (loading)
          SizedBox(
            width: 16,
            height: 16,
            child: CircularProgressIndicator(strokeWidth: 2, color: fg),
          )
        else if (icon != null)
          Icon(icon, size: 18, color: fg),
        if (loading || icon != null) const SizedBox(width: OvSpace.sm),
        Flexible(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: OvText.mono(fg, size: 13, weight: FontWeight.w700, spacing: 0.6),
          ),
        ),
      ],
    );

    final shape = RoundedRectangleBorder(borderRadius: OvRadius.mdAll);
    final minSize = Size(expanded ? double.infinity : 0, OvSpace.touch);

    final button = primary
        ? FilledButton(
            onPressed: enabled ? onPressed : null,
            style: FilledButton.styleFrom(
              backgroundColor: accent,
              foregroundColor: fg,
              disabledBackgroundColor: t.raised,
              disabledForegroundColor: t.textFaint,
              minimumSize: minSize,
              shape: shape,
              padding: const EdgeInsets.symmetric(horizontal: OvSpace.lg),
            ),
            child: child,
          )
        : OutlinedButton(
            onPressed: enabled ? onPressed : null,
            style: OutlinedButton.styleFrom(
              foregroundColor: accent,
              disabledForegroundColor: t.textFaint,
              side: BorderSide(color: enabled ? accent.withAlpha(140) : t.line),
              minimumSize: minSize,
              shape: shape,
              padding: const EdgeInsets.symmetric(horizontal: OvSpace.lg),
            ),
            child: child,
          );
    return button;
  }
}

class OvIconButton extends StatelessWidget {
  final IconData icon;
  final String tooltip;
  final VoidCallback? onPressed;
  final bool busy;
  final Color? color;

  const OvIconButton({
    super.key,
    required this.icon,
    required this.tooltip,
    required this.onPressed,
    this.busy = false,
    this.color,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return IconButton(
      tooltip: tooltip,
      onPressed: busy ? null : onPressed,
      constraints: const BoxConstraints(
        minWidth: OvSpace.touch,
        minHeight: OvSpace.touch,
      ),
      icon: busy
          ? SizedBox(
              width: 18,
              height: 18,
              child: CircularProgressIndicator(strokeWidth: 2, color: t.signal),
            )
          : Icon(icon, size: 22, color: color ?? t.text),
    );
  }
}

// ---------------------------------------------------------------------------
// Segmented control
// ---------------------------------------------------------------------------

class OvSegmented<T> extends StatelessWidget {
  final List<({T value, String label})> options;
  final T value;
  final ValueChanged<T> onChanged;

  const OvSegmented({
    super.key,
    required this.options,
    required this.value,
    required this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Container(
      padding: const EdgeInsets.all(3),
      decoration: BoxDecoration(
        color: t.surface,
        borderRadius: OvRadius.mdAll,
        border: Border.all(color: t.line),
      ),
      child: Row(
        children: [
          for (final o in options)
            Expanded(
              child: Semantics(
                button: true,
                selected: o.value == value,
                label: o.label,
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: () => onChanged(o.value),
                  child: AnimatedContainer(
                    duration: OvMotion.fast,
                    curve: OvMotion.curve,
                    constraints: const BoxConstraints(minHeight: 42),
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: o.value == value ? t.raised : Colors.transparent,
                      borderRadius: BorderRadius.circular(OvRadius.md - 2),
                      border: Border.all(
                        color: o.value == value ? t.signal : Colors.transparent,
                      ),
                    ),
                    child: Text(
                      o.label,
                      style: OvText.mono(
                        o.value == value ? t.signal : t.textDim,
                        size: 12,
                        weight: FontWeight.w700,
                        spacing: 0.6,
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Switch row
// ---------------------------------------------------------------------------

class OvSwitchRow extends StatelessWidget {
  final String title;
  final String? subtitle;
  final bool value;
  final ValueChanged<bool> onChanged;

  const OvSwitchRow({
    super.key,
    required this.title,
    this.subtitle,
    required this.value,
    required this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Container(
      decoration: BoxDecoration(
        border: Border(bottom: BorderSide(color: t.line)),
      ),
      child: SwitchListTile(
        value: value,
        onChanged: onChanged,
        contentPadding: const EdgeInsets.symmetric(horizontal: OvSpace.gutter),
        title: Text(title, style: OvText.sans(t.text, size: 15, weight: FontWeight.w500)),
        subtitle: subtitle == null
            ? null
            : Padding(
                padding: const EdgeInsets.only(top: 2),
                child: Text(subtitle!, style: OvText.sans(t.textDim, size: 12.5)),
              ),
      ),
    );
  }
}

/// Plain tappable row with title, subtitle and a trailing chevron.
class OvNavRow extends StatelessWidget {
  final String title;
  final String? subtitle;
  final IconData icon;
  final VoidCallback onTap;

  const OvNavRow({
    super.key,
    required this.title,
    this.subtitle,
    required this.icon,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return InkWell(
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 56),
        padding: const EdgeInsets.symmetric(
          horizontal: OvSpace.gutter,
          vertical: OvSpace.sm,
        ),
        decoration: BoxDecoration(
          border: Border(bottom: BorderSide(color: t.line)),
        ),
        child: Row(
          children: [
            Icon(icon, size: 20, color: t.textDim),
            const SizedBox(width: OvSpace.lg),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(title,
                      style: OvText.sans(t.text, size: 15, weight: FontWeight.w500)),
                  if (subtitle != null)
                    Text(subtitle!, style: OvText.sans(t.textDim, size: 12.5)),
                ],
              ),
            ),
            Icon(Icons.chevron_right_rounded, color: t.textFaint),
          ],
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Notice (inline banner with optional actions)
// ---------------------------------------------------------------------------

enum NoticeLevel { info, warn, error }

class NoticeAction {
  final String label;
  final VoidCallback onTap;
  const NoticeAction(this.label, this.onTap);
}

class Notice extends StatelessWidget {
  final NoticeLevel level;
  final String title;
  final String? body;
  final List<NoticeAction> actions;

  const Notice({
    super.key,
    required this.level,
    required this.title,
    this.body,
    this.actions = const [],
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final color = switch (level) {
      NoticeLevel.info => t.textDim,
      NoticeLevel.warn => t.caution,
      NoticeLevel.error => t.alert,
    };
    return Semantics(
      liveRegion: true,
      child: Container(
        margin: const EdgeInsets.symmetric(horizontal: OvSpace.gutter),
        decoration: BoxDecoration(
          color: t.surface,
          borderRadius: OvRadius.smAll,
          border: Border(left: BorderSide(color: color, width: 3)),
        ),
        padding: const EdgeInsets.fromLTRB(
          OvSpace.md,
          OvSpace.md,
          OvSpace.md,
          OvSpace.sm,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(title,
                style: OvText.mono(color, size: 12, weight: FontWeight.w700, spacing: 0.8)),
            if (body != null) ...[
              const SizedBox(height: 4),
              Text(body!,
                  maxLines: 4,
                  overflow: TextOverflow.ellipsis,
                  style: OvText.sans(t.text, size: 13.5)),
            ],
            if (actions.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(top: OvSpace.xs),
                child: Wrap(
                  spacing: OvSpace.sm,
                  children: [
                    for (final a in actions)
                      TextButton(
                        onPressed: a.onTap,
                        style: TextButton.styleFrom(
                          foregroundColor: color,
                          minimumSize: const Size(OvSpace.touch, 40),
                          padding: const EdgeInsets.symmetric(horizontal: OvSpace.sm),
                        ),
                        child: Text(
                          a.label.toUpperCase(),
                          style: OvText.mono(color,
                              size: 12, weight: FontWeight.w700, spacing: 0.8),
                        ),
                      ),
                  ],
                ),
              ),
          ],
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Empty state
// ---------------------------------------------------------------------------

class EmptyState extends StatelessWidget {
  final IconData icon;
  final String title;
  final String body;
  final String? actionLabel;
  final VoidCallback? onAction;

  const EmptyState({
    super.key,
    required this.icon,
    required this.title,
    required this.body,
    this.actionLabel,
    this.onAction,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Padding(
      padding: const EdgeInsets.all(OvSpace.xxl),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 40, color: t.textFaint),
          const SizedBox(height: OvSpace.lg),
          Text(title,
              textAlign: TextAlign.center,
              style: OvText.mono(t.text, size: 15, weight: FontWeight.w700)),
          const SizedBox(height: OvSpace.sm),
          Text(body,
              textAlign: TextAlign.center,
              style: OvText.sans(t.textDim, size: 13.5)),
          if (actionLabel != null && onAction != null) ...[
            const SizedBox(height: OvSpace.xl),
            OvButton(
              label: actionLabel!,
              onPressed: onAction,
              primary: false,
              expanded: false,
            ),
          ],
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Skeleton rows (first sync, nothing cached)
// ---------------------------------------------------------------------------

class SkeletonRows extends StatefulWidget {
  final int count;
  const SkeletonRows({super.key, this.count = 6});

  @override
  State<SkeletonRows> createState() => _SkeletonRowsState();
}

class _SkeletonRowsState extends State<SkeletonRows>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c;

  @override
  void initState() {
    super.initState();
    _c = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1200),
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final reduce = MediaQuery.of(context).disableAnimations;
    if (reduce) {
      _c.stop();
      _c.value = 0.5;
    } else if (!_c.isAnimating) {
      _c.repeat(reverse: true);
    }
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Semantics(
      label: 'Loading servers',
      child: ExcludeSemantics(
        child: AnimatedBuilder(
          animation: _c,
          builder: (context, _) {
            final c = Color.lerp(t.surface, t.raised, _c.value)!;
            return Column(
              children: [
                for (var i = 0; i < widget.count; i++)
                  Container(
                    height: 64,
                    padding: const EdgeInsets.symmetric(
                      horizontal: OvSpace.gutter,
                      vertical: OvSpace.md,
                    ),
                    decoration: BoxDecoration(
                      border: Border(bottom: BorderSide(color: t.line)),
                    ),
                    child: Row(
                      children: [
                        Container(width: 40, height: 40, color: c),
                        const SizedBox(width: OvSpace.md),
                        Expanded(
                          child: Column(
                            mainAxisAlignment: MainAxisAlignment.center,
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Container(width: 120, height: 12, color: c),
                              const SizedBox(height: 8),
                              Container(width: 80, height: 10, color: c),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
              ],
            );
          },
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Country monogram + signal bars (custom marks, no emoji, no stock icons)
// ---------------------------------------------------------------------------

class Monogram extends StatelessWidget {
  final String code;
  final bool active;
  final double size;

  const Monogram({
    super.key,
    required this.code,
    this.active = false,
    this.size = 40,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final text = code.length > 2 ? code.substring(0, 2) : code;
    return Container(
      width: size,
      height: size,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: active ? t.signal : t.raised,
        borderRadius: OvRadius.smAll,
        border: Border.all(color: active ? t.signal : t.line),
      ),
      child: Text(
        text.toUpperCase(),
        style: OvText.mono(active ? t.onSignal : t.text,
            size: size * 0.36, weight: FontWeight.w700, spacing: 0.5),
      ),
    );
  }
}

class SignalBars extends StatelessWidget {
  /// Latency in ms. Null means not measured.
  final int? pingMs;
  const SignalBars({super.key, required this.pingMs});

  static int levelFor(int? ms) {
    if (ms == null) return 0;
    if (ms < 80) return 4;
    if (ms < 150) return 3;
    if (ms < 280) return 2;
    return 1;
  }

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final level = levelFor(pingMs);
    final color = level >= 3 ? t.signal : (level == 2 ? t.caution : t.alert);
    return Semantics(
      label: pingMs == null ? 'Latency not measured' : 'Latency $pingMs milliseconds',
      child: ExcludeSemantics(
        child: CustomPaint(
          size: const Size(18, 14),
          painter: _BarsPainter(
            level: level,
            on: color,
            off: t.line,
          ),
        ),
      ),
    );
  }
}

class _BarsPainter extends CustomPainter {
  final int level;
  final Color on;
  final Color off;
  _BarsPainter({required this.level, required this.on, required this.off});

  @override
  void paint(Canvas canvas, Size size) {
    const bars = 4;
    final gap = 2.0;
    final w = (size.width - gap * (bars - 1)) / bars;
    for (var i = 0; i < bars; i++) {
      final h = size.height * (0.35 + 0.65 * (i + 1) / bars);
      final rect = Rect.fromLTWH(i * (w + gap), size.height - h, w, h);
      canvas.drawRect(rect, Paint()..color = i < level ? on : off);
    }
  }

  @override
  bool shouldRepaint(_BarsPainter old) =>
      old.level != level || old.on != on || old.off != off;
}
