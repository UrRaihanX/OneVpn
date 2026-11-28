import 'package:flutter/material.dart';
import '../models/vpn_server.dart';
import '../theme/app_theme.dart';

class ServerCard extends StatelessWidget {
  final VpnServer server;
  final bool selected;
  final VoidCallback onTap;

  const ServerCard({
    super.key,
    required this.server,
    required this.selected,
    required this.onTap,
  });

  Color _pingColor(int? ms) {
    if (ms == null) return OneVpnColors.textMuted;
    if (ms < 120) return OneVpnColors.emerald;
    if (ms < 260) return OneVpnColors.amber;
    return OneVpnColors.rose;
  }

  @override
  Widget build(BuildContext context) {
    final pingColor = _pingColor(server.pingMs);

    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(18),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 200),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
        decoration: BoxDecoration(
          color: selected ? OneVpnColors.surfaceLight : OneVpnColors.surface,
          borderRadius: BorderRadius.circular(18),
          border: Border.all(
            color: selected ? OneVpnColors.cyan : OneVpnColors.border,
            width: selected ? 1.5 : 1,
          ),
        ),
        child: Row(
          children: [
            Container(
              width: 44,
              height: 44,
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: OneVpnColors.bgDark,
                borderRadius: BorderRadius.circular(13),
                border: Border.all(color: OneVpnColors.border),
              ),
              child: Text(
                server.flag,
                style: const TextStyle(fontSize: 22),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    server.country,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: OneVpnColors.textPrimary,
                      fontSize: 15,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 3),
                  Text(
                    server.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: OneVpnColors.textSecondary,
                      fontSize: 12,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 8),
            Column(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: [
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                  decoration: BoxDecoration(
                    color: OneVpnColors.blue.withAlpha(38),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(
                    server.protocol,
                    style: const TextStyle(
                      color: OneVpnColors.cyan,
                      fontSize: 10,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
                const SizedBox(height: 5),
                Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.signal_cellular_alt_rounded, size: 14, color: pingColor),
                    const SizedBox(width: 3),
                    Text(
                      server.pingMs != null ? '${server.pingMs} ms' : 'Auto',
                      style: TextStyle(
                        color: pingColor,
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
