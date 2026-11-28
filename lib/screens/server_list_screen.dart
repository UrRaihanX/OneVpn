import 'package:flutter/material.dart';
import '../services/vpn_controller.dart';
import '../theme/app_theme.dart';
import '../widgets/server_card.dart';

class ServerListScreen extends StatefulWidget {
  final VpnController controller;

  const ServerListScreen({super.key, required this.controller});

  @override
  State<ServerListScreen> createState() => _ServerListScreenState();
}

class _ServerListScreenState extends State<ServerListScreen> {
  String _query = '';
  String _protocolFilter = 'ALL';

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        final ctrl = widget.controller;
        final filtered = ctrl.servers.where((s) {
          if (_protocolFilter != 'ALL' && s.protocol != _protocolFilter) {
            return false;
          }
          if (_query.isNotEmpty) {
            final q = _query.toLowerCase();
            return s.name.toLowerCase().contains(q) ||
                s.country.toLowerCase().contains(q) ||
                s.path.toLowerCase().contains(q);
          }
          return true;
        }).toList();

        return Scaffold(
          appBar: AppBar(
            title: Text('Servers (${ctrl.servers.length})'),
            actions: [
              IconButton(
                tooltip: 'Measure Ping',
                onPressed: ctrl.isPinging ? null : () => ctrl.pingAllServers(),
                icon: ctrl.isPinging
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.speed_rounded),
              ),
              IconButton(
                tooltip: 'Sync from GitHub',
                onPressed: ctrl.isSyncing ? null : () => ctrl.syncServers(force: true),
                icon: ctrl.isSyncing
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.sync_rounded),
              ),
            ],
          ),
          body: Column(
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 4, 16, 10),
                child: TextField(
                  onChanged: (v) => setState(() => _query = v.trim()),
                  style: const TextStyle(color: OneVpnColors.textPrimary),
                  decoration: InputDecoration(
                    hintText: 'Search country or .ovpn server...',
                    hintStyle: const TextStyle(color: OneVpnColors.textMuted),
                    prefixIcon: const Icon(Icons.search_rounded, color: OneVpnColors.textMuted),
                    filled: true,
                    fillColor: OneVpnColors.surface,
                    contentPadding: const EdgeInsets.symmetric(vertical: 12),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(16),
                      borderSide: const BorderSide(color: OneVpnColors.border),
                    ),
                    enabledBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(16),
                      borderSide: const BorderSide(color: OneVpnColors.border),
                    ),
                    focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(16),
                      borderSide: const BorderSide(color: OneVpnColors.cyan),
                    ),
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Row(
                  children: [
                    for (final proto in ['ALL', 'UDP', 'TCP'])
                      Padding(
                        padding: const EdgeInsets.only(right: 8),
                        child: ChoiceChip(
                          label: Text(proto),
                          selected: _protocolFilter == proto,
                          selectedColor: OneVpnColors.cyan.withAlpha(45),
                          backgroundColor: OneVpnColors.surface,
                          labelStyle: TextStyle(
                            color: _protocolFilter == proto
                                ? OneVpnColors.cyan
                                : OneVpnColors.textSecondary,
                            fontWeight: FontWeight.w700,
                            fontSize: 12,
                          ),
                          side: BorderSide(
                            color: _protocolFilter == proto
                                ? OneVpnColors.cyan
                                : OneVpnColors.border,
                          ),
                          onSelected: (_) => setState(() => _protocolFilter = proto),
                        ),
                      ),
                    const Spacer(),
                    TextButton.icon(
                      onPressed: ctrl.servers.isEmpty
                          ? null
                          : () async {
                              Navigator.pop(context);
                              await ctrl.connectSmartFastest();
                            },
                      icon: const Icon(Icons.bolt_rounded, size: 18, color: OneVpnColors.cyan),
                      label: const Text(
                        'Fastest',
                        style: TextStyle(
                          color: OneVpnColors.cyan,
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 8),
              Expanded(
                child: RefreshIndicator(
                  color: OneVpnColors.cyan,
                  backgroundColor: OneVpnColors.surface,
                  onRefresh: () => ctrl.syncServers(force: true),
                  child: filtered.isEmpty
                      ? ListView(
                          padding: const EdgeInsets.all(32),
                          children: [
                            const SizedBox(height: 60),
                            const Icon(
                              Icons.cloud_off_rounded,
                              size: 56,
                              color: OneVpnColors.textMuted,
                            ),
                            const SizedBox(height: 16),
                            Text(
                              ctrl.servers.isEmpty
                                  ? 'No .ovpn servers found in GitHub repo'
                                  : 'No matching servers',
                              textAlign: TextAlign.center,
                              style: const TextStyle(
                                color: OneVpnColors.textPrimary,
                                fontSize: 16,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                            const SizedBox(height: 8),
                            const Text(
                              'Upload .ovpn files to UrRaihanX/OneVpnServer and pull down to refresh.',
                              textAlign: TextAlign.center,
                              style: TextStyle(
                                color: OneVpnColors.textSecondary,
                                fontSize: 13,
                              ),
                            ),
                          ],
                        )
                      : ListView.separated(
                          padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
                          itemCount: filtered.length,
                          separatorBuilder: (_, __) => const SizedBox(height: 10),
                          itemBuilder: (context, index) {
                            final server = filtered[index];
                            final isSelected = ctrl.selectedServer?.path == server.path;
                            return ServerCard(
                              server: server,
                              selected: isSelected,
                              onTap: () async {
                                await ctrl.selectServer(
                                  server,
                                  reconnectIfConnected: true,
                                );
                                if (context.mounted) Navigator.pop(context);
                              },
                            );
                          },
                        ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}
