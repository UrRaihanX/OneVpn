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
    if (state == AppLifecycleState.resumed) _controller.syncServers();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _controller.dispose();
    super.dispose();
  }

  void _openServers() => Navigator.push(context, MaterialPageRoute(
    builder: (_) => ServerListScreen(controller: _controller),
  ));

  void _openSettings() => Navigator.push(context, MaterialPageRoute(
    builder: (_) => SettingsScreen(controller: _controller),
  ));

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        final c = _controller;
        final selected = c.selectedServer;
        final connected = c.isConnected;
        final connecting = c.isConnecting;
        final statusColor = connected ? OneVpnColors.emerald :
            connecting ? OneVpnColors.amber : OneVpnColors.textSecondary;
        return Scaffold(
          body: SafeArea(
            child: CustomScrollView(
              physics: const AlwaysScrollableScrollPhysics(),
              slivers: [
                SliverPadding(
                  padding: const EdgeInsets.fromLTRB(22, 12, 22, 28),
                  sliver: SliverList(delegate: SliverChildListDelegate([
                    Row(children: [
                      Container(
                        width: 42, height: 42,
                        decoration: BoxDecoration(color: OneVpnColors.surface, borderRadius: BorderRadius.circular(13), border: Border.all(color: OneVpnColors.border)),
                        clipBehavior: Clip.antiAlias,
                        child: Image.asset('assets/images/logo.png', fit: BoxFit.cover),
                      ),
                      const SizedBox(width: 11),
                      const Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text('onevpn', style: TextStyle(color: OneVpnColors.textPrimary, fontSize: 21, fontWeight: FontWeight.w900, letterSpacing: -0.8)),
                        Text('PRIVATE BY DESIGN', style: TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w800, letterSpacing: 1.8)),
                      ]),
                      const Spacer(),
                      _IconAction(icon: c.isSyncing ? Icons.sync : Icons.sync_rounded, label: 'Sync servers', onTap: c.isSyncing ? null : () => c.syncServers(force: true)),
                      const SizedBox(width: 8),
                      _IconAction(icon: Icons.tune_rounded, label: 'Settings', onTap: _openSettings),
                    ]),
                    const SizedBox(height: 28),
                    Row(children: [
                      const _Eyebrow('SECURE CONNECTION'),
                      const Spacer(),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                        decoration: BoxDecoration(color: OneVpnColors.surface, borderRadius: BorderRadius.circular(20), border: Border.all(color: OneVpnColors.border)),
                        child: Row(children: [
                          Container(width: 6, height: 6, decoration: BoxDecoration(color: c.isSyncing ? OneVpnColors.amber : OneVpnColors.emerald, shape: BoxShape.circle)),
                          const SizedBox(width: 7),
                          Text(c.isSyncing ? 'SYNCING' : '${c.servers.length} LOCATIONS', style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 9, fontWeight: FontWeight.w800, letterSpacing: 1)),
                        ]),
                      ),
                    ]),
                    const SizedBox(height: 12),
                    Text(connected ? 'You’re protected.' : connecting ? 'Building your tunnel.' : 'Your internet.\nYour business.',
                      style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 34, height: 1.08, fontWeight: FontWeight.w800, letterSpacing: -1.4)),
                    const SizedBox(height: 8),
                    Text(connected ? 'Your traffic is routed through an encrypted VPN connection.' : 'A quieter, safer connection starts with one tap.',
                      style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 13, height: 1.5)),
                    const SizedBox(height: 26),
                    Container(
                      padding: const EdgeInsets.fromLTRB(16, 18, 16, 16),
                      decoration: BoxDecoration(color: OneVpnColors.surface, borderRadius: BorderRadius.circular(24), border: Border.all(color: OneVpnColors.border)),
                      child: Column(children: [
                        Row(children: [
                          const _Eyebrow('TUNNEL STATUS'),
                          const Spacer(),
                          Text(c.stageLabel.toUpperCase(), style: TextStyle(color: statusColor, fontSize: 9, fontWeight: FontWeight.w900, letterSpacing: 1.1)),
                        ]),
                        const SizedBox(height: 10),
                        ConnectButton(isConnected: connected, isConnecting: connecting, onTap: c.toggleConnection),
                        const SizedBox(height: 8),
                        Text(connected ? (c.status?.duration ?? '00:00:00') : connecting ? 'Establishing secure route' : 'Tap to connect',
                          style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 12, fontWeight: FontWeight.w600, letterSpacing: 0.4)),
                        if (c.lastError != null || c.statusMessage != null) ...[
                          const SizedBox(height: 14),
                          Container(width: double.infinity, padding: const EdgeInsets.all(12),
                            decoration: BoxDecoration(color: OneVpnColors.rose.withAlpha(18), borderRadius: BorderRadius.circular(12), border: Border.all(color: OneVpnColors.rose.withAlpha(75))),
                            child: Text(c.lastError ?? c.statusMessage!, style: const TextStyle(color: Color(0xFFFFA3A3), fontSize: 12), textAlign: TextAlign.center)),
                        ],
                      ]),
                    ),
                    const SizedBox(height: 18),
                    Row(children: [
                      Expanded(child: _MetricPanel(icon: Icons.arrow_downward_rounded, label: 'DOWNLOAD', value: connected ? (c.status?.byteIn ?? '—') : '—')),
                      const SizedBox(width: 10),
                      Expanded(child: _MetricPanel(icon: Icons.arrow_upward_rounded, label: 'UPLOAD', value: connected ? (c.status?.byteOut ?? '—') : '—')),
                    ]),
                    const SizedBox(height: 25),
                    Row(children: [
                      const Text('VPN LOCATION', style: TextStyle(color: OneVpnColors.textPrimary, fontSize: 14, fontWeight: FontWeight.w800, letterSpacing: 0.3)),
                      const Spacer(),
                      TextButton(onPressed: _openServers, child: const Text('All servers  →', style: TextStyle(color: OneVpnColors.cyan, fontSize: 12, fontWeight: FontWeight.w700))),
                    ]),
                    const SizedBox(height: 8),
                    Material(
                      color: OneVpnColors.surface, borderRadius: BorderRadius.circular(18),
                      child: InkWell(
                        borderRadius: BorderRadius.circular(18), onTap: _openServers,
                        child: Padding(padding: const EdgeInsets.all(15), child: Row(children: [
                          Container(width: 46, height: 46, alignment: Alignment.center, decoration: BoxDecoration(color: OneVpnColors.surfaceLight, borderRadius: BorderRadius.circular(14)), child: Text(selected?.flag ?? '🌐', style: const TextStyle(fontSize: 24))),
                          const SizedBox(width: 12),
                          Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                            Text(selected?.country ?? 'Choose a location', style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 14, fontWeight: FontWeight.w800)),
                            const SizedBox(height: 3),
                            Text(selected == null ? 'Browse available VPN endpoints' : '${selected.name}  ·  ${selected.protocol}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 11)),
                          ])),
                          const Icon(Icons.chevron_right_rounded, color: OneVpnColors.textMuted),
                        ])),
                      ),
                    ),
                    const SizedBox(height: 12),
                    SizedBox(width: double.infinity, height: 50,
                      child: OutlinedButton.icon(
                        onPressed: c.isPinging || c.servers.isEmpty ? null : c.connectSmartFastest,
                        style: OutlinedButton.styleFrom(foregroundColor: OneVpnColors.cyan, side: const BorderSide(color: OneVpnColors.border), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                        icon: c.isPinging ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.bolt_rounded, size: 18),
                        label: Text(c.isPinging ? 'TESTING SERVER LATENCY…' : 'CONNECT TO FASTEST SERVER', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 0.8)),
                      )),
                    const SizedBox(height: 22),
                    Row(children: [
                      const Icon(Icons.verified_user_outlined, size: 15, color: OneVpnColors.cyan),
                      const SizedBox(width: 8),
                      Expanded(child: Text(connected ? 'VPN tunnel active · OpenVPN' : 'OpenVPN encryption · GitHub server sync', style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 10))),
                      Text(c.lastSyncedAt == null ? 'NOT SYNCED' : 'SYNCED ${c.lastSyncedAt!.hour.toString().padLeft(2, '0')}:${c.lastSyncedAt!.minute.toString().padLeft(2, '0')}', style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w800, letterSpacing: 0.5)),
                    ]),
                  ])),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

class _Eyebrow extends StatelessWidget {
  final String text;
  const _Eyebrow(this.text);
  @override
  Widget build(BuildContext context) => Text(text, style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w900, letterSpacing: 1.5));
}

class _IconAction extends StatelessWidget {
  final IconData icon; final String label; final VoidCallback? onTap;
  const _IconAction({required this.icon, required this.label, required this.onTap});
  @override
  Widget build(BuildContext context) => Tooltip(message: label, child: Material(
    color: OneVpnColors.surface, borderRadius: BorderRadius.circular(12),
    child: InkWell(onTap: onTap, borderRadius: BorderRadius.circular(12),
      child: SizedBox(width: 40, height: 40, child: Icon(icon, size: 19, color: onTap == null ? OneVpnColors.textMuted : OneVpnColors.textSecondary))),
  ));
}

class _MetricPanel extends StatelessWidget {
  final IconData icon; final String label; final String value;
  const _MetricPanel({required this.icon, required this.label, required this.value});
  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.all(14),
    decoration: BoxDecoration(color: OneVpnColors.canvas, borderRadius: BorderRadius.circular(15), border: Border.all(color: OneVpnColors.border)),
    child: Row(children: [
      Icon(icon, color: OneVpnColors.cyan, size: 17), const SizedBox(width: 9),
      Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(label, style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 8, fontWeight: FontWeight.w900, letterSpacing: 1)),
        const SizedBox(height: 4),
        Text(value, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 13, fontWeight: FontWeight.w800)),
      ])),
    ]),
  );
}
