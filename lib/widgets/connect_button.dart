import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

class ConnectButton extends StatefulWidget {
  final bool isConnected;
  final bool isConnecting;
  final VoidCallback onTap;

  const ConnectButton({
    super.key,
    required this.isConnected,
    required this.isConnecting,
    required this.onTap,
  });

  @override
  State<ConnectButton> createState() => _ConnectButtonState();
}

class _ConnectButtonState extends State<ConnectButton>
    with SingleTickerProviderStateMixin {
  late final AnimationController _pulseCtrl;

  @override
  void initState() {
    super.initState();
    _pulseCtrl = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1800),
    )..repeat();
  }

  @override
  void dispose() {
    _pulseCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final Color activeColor = widget.isConnected
        ? OneVpnColors.emerald
        : widget.isConnecting
            ? OneVpnColors.amber
            : OneVpnColors.cyan;

    return GestureDetector(
      onTap: widget.onTap,
      child: SizedBox(
        width: 220,
        height: 220,
        child: Stack(
          alignment: Alignment.center,
          children: [
            if (widget.isConnected || widget.isConnecting)
              AnimatedBuilder(
                animation: _pulseCtrl,
                builder: (context, _) {
                  final t = _pulseCtrl.value;
                  return Container(
                    width: 156 + (64 * t),
                    height: 156 + (64 * t),
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      border: Border.all(
                        color: activeColor.withAlpha(((1 - t) * 140).round()),
                        width: 2.5,
                      ),
                    ),
                  );
                },
              ),
            // Outer glass ring
            Container(
              width: 178,
              height: 178,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: OneVpnColors.surface,
                border: Border.all(
                  color: activeColor.withAlpha(90),
                  width: 2,
                ),
                boxShadow: [
                  BoxShadow(
                    color: activeColor.withAlpha(widget.isConnected ? 85 : 40),
                    blurRadius: 34,
                    spreadRadius: 2,
                  ),
                ],
              ),
            ),
            // Inner gradient power orb
            AnimatedContainer(
              duration: const Duration(milliseconds: 300),
              width: 142,
              height: 142,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: widget.isConnected
                      ? [const Color(0xFF10B981), const Color(0xFF059669)]
                      : widget.isConnecting
                          ? [const Color(0xFFF59E0B), const Color(0xFFD97706)]
                          : [OneVpnColors.cyan, OneVpnColors.blue],
                ),
                boxShadow: [
                  BoxShadow(
                    color: activeColor.withAlpha(110),
                    blurRadius: 20,
                    offset: const Offset(0, 6),
                  ),
                ],
              ),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  if (widget.isConnecting)
                    const SizedBox(
                      width: 38,
                      height: 38,
                      child: CircularProgressIndicator(
                        strokeWidth: 3.5,
                        color: Colors.white,
                      ),
                    )
                  else
                    const Icon(
                      Icons.power_settings_new_rounded,
                      size: 48,
                      color: Colors.white,
                    ),
                  const SizedBox(height: 6),
                  Text(
                    widget.isConnected
                        ? 'CONNECTED'
                        : widget.isConnecting
                            ? 'CONNECTING'
                            : 'CONNECT',
                    style: const TextStyle(
                      color: Colors.white,
                      fontSize: 12,
                      fontWeight: FontWeight.w800,
                      letterSpacing: 1.4,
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
