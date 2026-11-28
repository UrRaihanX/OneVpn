import 'package:flutter/material.dart';
import '../services/vpn_controller.dart';
import '../theme/app_theme.dart';
import '../widgets/connect_button.dart';
import '../widgets/traffic_stats_row.dart';
import 'server_list_screen.dart';
import 'settings_screen.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  final VpnController _controller = VpnController();

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _controller.init();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    // Auto-check GitHub for added/edited/deleted .ovpn servers when app returns to foreground
    if (state == AppLifecycleState.resumed) {
      _controller.syncServers();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _controller.dispose();
    super.dispose();
  }

  String _formatSyncTime(DateTime? dt) {
    if (dt == null) return 'Syncing...';
    final h = dt.hour.toString().padLeft(2, '0');
    final m = dt.minute.toString().padLeft(2, '0');
    return 'Synced $h:$m';
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        final selected = _controller.selectedServer;
        final duration = _controller.isConnected
            ? (_controller.status?.duration ?? '00:00:00')
            : '00:00:00';

        return Scaffold(
          body: Container(
            decoration: const BoxDecoration(
              gradient: RadialGradient(
                center: Alignment(0, -0.65),
                radius: 1.2,
                colors: [
                  Color(0xFF0B1C42),
                  OneVpnColors.bgDark,
                ],
              ),
            ),
            child: SafeArea(
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 12),
                child: Column(
                  children: [
                    // Top Brand Bar
                    Row(
                      children: [
                        ClipRRect(
                          borderRadius: BorderRadius.circular(12),
                          child: Image.asset(
                            'assets/images/logo.png',
                            width: 40,
                            height: 40,
                            fit: BoxFit.cover,
                          ),
                        ),
                        const SizedBox(width: 10),
                        const Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'OneVPN',
                              style: TextStyle(
                                color: OneVpnColors.textPrimary,
                                fontSize: 20,
                                fontWeight: FontWeight.w800,
                                letterSpacing: 0.4,
                              ),
                            ),
                            Text(
                              'Live GitHub Auto-Sync',
                              style: TextStyle(
                                color: OneVpnColors.cyan,
                                fontSize: 11,
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ],
                        ),
                        const Spacer(),
                        IconButton(
                          tooltip: 'Sync Servers',
                          onPressed: _controller.isSyncing
                              ? null
                              : () => _controller.syncServers(force: true),
                          icon: _controller.isSyncing
                              ? const SizedBox(
                                  width: 20,
                                  height: 20,
                                  child: CircularProgressIndicator(
                                    strokeWidth: 2,
                                    color: OneVpnColors.cyan,
                                  ),
                                )
                              : const Icon(Icons.sync_rounded, color: OneVpnColors.textPrimary),
                        ),
                        IconButton(
                          tooltip: 'Settings',
                          onPressed: () {
                            Navigator.push(
                              context,
                              MaterialPageRoute(
                                builder: (_) => SettingsScreen(controller: _controller),
                              ),
                            );
                          },
                          icon: const Icon(Icons.tune_rounded, color: OneVpnColors.textPrimary),
                        ),
                      ],
                    ),

                    const SizedBox(height: 16),

                    // Live Sync Status Pill
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
                      decoration: BoxDecoration(
                        color: OneVpnColors.surface.withAlpha(220),
                        borderRadius: BorderRadius.circular(24),
                        border: Border.all(color: OneVpnColors.border),
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 8,
                            height: 8,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: _controller.isConnected
                                  ? OneVpnColors.emerald
                                  : OneVpnColors.cyan,
                            ),
                          ),
                          const SizedBox(width: 8),
                          Text(
                            '${_controller.servers.length} Servers • ${_formatSyncTime(_controller.lastSyncedAt)}',
                            style: const TextStyle(
                              color: OneVpnColors.textSecondary,
                              fontSize: 12,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ],
                      ),
                    ),

                    const Spacer(),

                    // Main Connect Orb
                    ConnectButton(
                      isConnected: _controller.isConnected,
                      isConnecting: _controller.isConnecting,
                      onTap: _controller.toggleConnection,
                    ),

                    const SizedBox(height: 16),

                    // Stage & Session Timer
                    Text(
                      _controller.stageLabel,
                      style: TextStyle(
                        color: _controller.isConnected
                            ? OneVpnColors.emerald
                            : OneVpnColors.textPrimary,
                        fontSize: 16,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      duration,
                      style: const TextStyle(
                        color: OneVpnColors.textSecondary,
                        fontSize: 24,
                        fontWeight: FontWeight.w700,
                        letterSpacing: 2,
                      ),
                    ),

                    if (_controller.lastError != null || _controller.statusMessage != null) ...[
                      const SizedBox(height: 10),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                        decoration: BoxDecoration(
                          color: OneVpnColors.rose.withAlpha(28),
                          borderRadius: BorderRadius.circular(12),
                          border: Border.all(color: OneVpnColors.rose.withAlpha(90)),
                        ),
                        child: Text(
                          _controller.lastError ?? _controller.statusMessage!,
                          textAlign: TextAlign.center,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            color: Color(0xFFFCA5A5),
                            fontSize: 12,
                          ),
                        ),
                      ),
                    ],

                    const Spacer(),

                    // Traffic Stats
                    TrafficStatsRow(
                      status: _controller.status,
                      isConnected: _controller.isConnected,
                    ),

                    const SizedBox(height: 14),

                    // Selected Server Selector Card
                    InkWell(
                      onTap: () {
                        Navigator.push(
                          context,
                          MaterialPageRoute(
                            builder: (_) => ServerListScreen(controller: _controller),
                          ),
                        );
                      },
                      borderRadius: BorderRadius.circular(20),
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
                        decoration: BoxDecoration(
                          color: OneVpnColors.surface,
                          borderRadius: BorderRadius.circular(20),
                          border: Border.all(color: OneVpnColors.border),
                        ),
                        child: Row(
                          children: [
                            Container(
                              width: 46,
                              height: 46,
                              alignment: Alignment.center,
                              decoration: BoxDecoration(
                                color: OneVpnColors.bgDark,
                                borderRadius: BorderRadius.circular(14),
                                border: Border.all(color: OneVpnColors.border),
                              ),
                              child: Text(
                                selected?.flag ?? '🌐',
                                style: const TextStyle(fontSize: 24),
                              ),
                            ),
                            const SizedBox(width: 12),
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    selected?.country ?? 'Select VPN Server',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: const TextStyle(
                                      color: OneVpnColors.textPrimary,
                                      fontSize: 15,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                  const SizedBox(height: 2),
                                  Text(
                                    selected != null
                                        ? '${selected.name} • ${selected.protocol}'
                                        : 'Tap to browse GitHub .ovpn servers',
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
                            Container(
                              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                              decoration: BoxDecoration(
                                color: OneVpnColors.cyan.withAlpha(28),
                                borderRadius: BorderRadius.circular(12),
                              ),
                              child: const Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Text(
                                    'Change',
                                    style: TextStyle(
                                      color: OneVpnColors.cyan,
                                      fontSize: 12,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                  SizedBox(width: 2),
                                  Icon(
                                    Icons.chevron_right_rounded,
                                    size: 16,
                                    color: OneVpnColors.cyan,
                                  ),
                                ],
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),

                    const SizedBox(height: 10),

                    // Quick Smart Fastest Button
                    SizedBox(
                      width: double.infinity,
                      height: 46,
                      child: OutlinedButton.icon(
                        style: OutlinedButton.styleFrom(
                          foregroundColor: OneVpnColors.cyan,
                          backgroundColor: OneVpnColors.surface.withAlpha(140),
                          side: BorderSide(color: OneVpnColors.cyan.withAlpha(90)),
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(16),
                          ),
                        ),
                        onPressed: _controller.isPinging || _controller.servers.isEmpty
                            ? null
                            : _controller.connectSmartFastest,
                        icon: _controller.isPinging
                            ? const SizedBox(
                                width: 16,
                                height: 16,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                  color: OneVpnColors.cyan,
                                ),
                              )
                            : const Icon(Icons.bolt_rounded, size: 18),
                        label: Text(
                          _controller.isPinging
                              ? 'Testing Server Latency...'
                              : 'Smart Fastest Server',
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
      },
    );
  }
}
