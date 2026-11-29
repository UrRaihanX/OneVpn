import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

class ConnectButton extends StatefulWidget {
  final bool isConnected;
  final bool isConnecting;
  final VoidCallback onTap;
  const ConnectButton({super.key, required this.isConnected, required this.isConnecting, required this.onTap});
  @override
  State<ConnectButton> createState() => _ConnectButtonState();
}

class _ConnectButtonState extends State<ConnectButton> with SingleTickerProviderStateMixin {
  late final AnimationController _pulseCtrl;
  @override
  void initState() {
    super.initState();
    _pulseCtrl = AnimationController(vsync: this, duration: const Duration(milliseconds: 1900))..repeat();
  }
  @override
  void dispose() { _pulseCtrl.dispose(); super.dispose(); }

  @override
  Widget build(BuildContext context) {
    final active = widget.isConnected ? OneVpnColors.emerald :
        widget.isConnecting ? OneVpnColors.amber : OneVpnColors.cyan;
    return Semantics(
      button: true,
      label: widget.isConnected ? 'Disconnect VPN' : widget.isConnecting ? 'VPN connecting' : 'Connect VPN',
      child: GestureDetector(
        onTap: widget.onTap,
        child: SizedBox(width: 220, height: 220, child: Stack(alignment: Alignment.center, children: [
          if (widget.isConnected || widget.isConnecting)
            AnimatedBuilder(animation: _pulseCtrl, builder: (context, _) {
              final t = _pulseCtrl.value;
              return Container(width: 158 + 54 * t, height: 158 + 54 * t,
                decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: active.withAlpha(((1 - t) * 85).round()), width: 1.4)));
            }),
          Container(width: 174, height: 174, decoration: BoxDecoration(
            shape: BoxShape.circle, border: Border.all(color: active.withAlpha(110), width: 1.5), color: OneVpnColors.canvas,
          )),
          AnimatedContainer(duration: const Duration(milliseconds: 260), width: 142, height: 142,
            decoration: BoxDecoration(shape: BoxShape.circle, color: active, border: Border.all(color: Colors.white.withAlpha(55), width: 1)),
            child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
              if (widget.isConnecting)
                const SizedBox(width: 35, height: 35, child: CircularProgressIndicator(strokeWidth: 2.8, color: OneVpnColors.bgDark))
              else
                const Icon(Icons.power_settings_new_rounded, size: 42, color: OneVpnColors.bgDark),
              const SizedBox(height: 7),
              Text(widget.isConnected ? 'DISCONNECT' : widget.isConnecting ? 'CONNECTING' : 'CONNECT',
                style: const TextStyle(color: OneVpnColors.bgDark, fontSize: 10, fontWeight: FontWeight.w900, letterSpacing: 1.25)),
            ]),
          ),
        ])),
      ),
    );
  }
}
