import 'package:flutter/material.dart';
import 'package:openvpn_flutter/openvpn_flutter.dart';
import '../theme/app_theme.dart';

class TrafficStatsRow extends StatelessWidget {
  final VpnStatus? status;
  final bool isConnected;

  const TrafficStatsRow({
    super.key,
    required this.status,
    required this.isConnected,
  });

  static String _formatBytes(dynamic raw) {
    final bytes = int.tryParse('${raw ?? 0}') ?? 0;
    if (bytes <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    double val = bytes.toDouble();
    int unit = 0;
    while (val >= 1024 && unit < units.length - 1) {
      val /= 1024;
      unit++;
    }
    return '${val.toStringAsFixed(unit == 0 ? 0 : 1)} ${units[unit]}';
  }

  static String _formatSpeed(int? bps) {
    if (bps == null || bps <= 0) return '0 B/s';
    return '${_formatBytes(bps)}/s';
  }

  @override
  Widget build(BuildContext context) {
    final downSpeed = isConnected ? _formatSpeed(status?.speedIn) : '0 B/s';
    final upSpeed = isConnected ? _formatSpeed(status?.speedOut) : '0 B/s';
    final downTotal = isConnected ? _formatBytes(status?.byteIn) : '0 B';
    final upTotal = isConnected ? _formatBytes(status?.byteOut) : '0 B';

    return Row(
      children: [
        Expanded(
          child: _MetricTile(
            icon: Icons.arrow_downward_rounded,
            accent: OneVpnColors.cyan,
            label: 'DOWNLOAD',
            speed: downSpeed,
            total: downTotal,
          ),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: _MetricTile(
            icon: Icons.arrow_upward_rounded,
            accent: OneVpnColors.blue,
            label: 'UPLOAD',
            speed: upSpeed,
            total: upTotal,
          ),
        ),
      ],
    );
  }
}

class _MetricTile extends StatelessWidget {
  final IconData icon;
  final Color accent;
  final String label;
  final String speed;
  final String total;

  const _MetricTile({
    required this.icon,
    required this.accent,
    required this.label,
    required this.speed,
    required this.total,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
      decoration: BoxDecoration(
        color: OneVpnColors.surface,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: OneVpnColors.border),
      ),
      child: Row(
        children: [
          Container(
            width: 38,
            height: 38,
            decoration: BoxDecoration(
              color: accent.withAlpha(30),
              borderRadius: BorderRadius.circular(12),
            ),
            child: Icon(icon, color: accent, size: 20),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  label,
                  style: const TextStyle(
                    color: OneVpnColors.textMuted,
                    fontSize: 10,
                    fontWeight: FontWeight.w700,
                    letterSpacing: 1.0,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  speed,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: OneVpnColors.textPrimary,
                    fontSize: 14,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                Text(
                  'Total: $total',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: OneVpnColors.textSecondary,
                    fontSize: 11,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
