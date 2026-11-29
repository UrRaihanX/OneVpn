import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/vpn_server.dart';
import '../services/vpn_controller.dart';
import '../theme/app_theme.dart';

class ServerListScreen extends StatefulWidget {
  final VpnController controller;
  const ServerListScreen({super.key, required this.controller});
  @override
  State<ServerListScreen> createState() => _ServerListScreenState();
}

class _ServerListScreenState extends State<ServerListScreen> {
  final TextEditingController _search = TextEditingController();
  String _query = '';
  String _protocolFilter = 'ALL';
  String _scope = 'ALL';
  Set<String> _favorites = {};
  List<String> _recent = [];

  @override
  void initState() { super.initState(); _loadLocalLists(); }
  Future<void> _loadLocalLists() async {
    final p = await SharedPreferences.getInstance();
    if (!mounted) return;
    setState(() {
      _favorites = (p.getStringList('onevpn_favorite_servers') ?? []).toSet();
      _recent = p.getStringList('onevpn_recent_servers') ?? [];
    });
  }
  Future<void> _toggleFavorite(VpnServer server) async {
    final p = await SharedPreferences.getInstance();
    setState(() {
      if (_favorites.contains(server.path)) { _favorites.remove(server.path); }
      else { _favorites.add(server.path); }
    });
    await p.setStringList('onevpn_favorite_servers', _favorites.toList());
  }
  Future<void> _remember(VpnServer server) async {
    final p = await SharedPreferences.getInstance();
    _recent.remove(server.path);
    _recent.insert(0, server.path);
    if (_recent.length > 12) _recent = _recent.take(12).toList();
    await p.setStringList('onevpn_recent_servers', _recent);
  }

  @override
  void dispose() { _search.dispose(); super.dispose(); }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        final c = widget.controller;
        final filtered = c.servers.where((s) {
          if (_protocolFilter != 'ALL' && s.protocol != _protocolFilter) return false;
          if (_scope == 'FAVORITES' && !_favorites.contains(s.path)) return false;
          if (_scope == 'RECENT' && !_recent.contains(s.path)) return false;
          if (_query.isNotEmpty) {
            final q = _query.toLowerCase();
            return s.name.toLowerCase().contains(q) || s.country.toLowerCase().contains(q) || s.path.toLowerCase().contains(q);
          }
          return true;
        }).toList()
          ..sort((a, b) {
            if (_scope == 'RECENT') return _recent.indexOf(a.path).compareTo(_recent.indexOf(b.path));
            if (_scope == 'FAVORITES') return a.country.compareTo(b.country);
            return a.country.compareTo(b.country);
          });
        return Scaffold(
          appBar: AppBar(
            title: const Text('Choose a location'),
            actions: [
              IconButton(tooltip: 'Test latency', onPressed: c.isPinging ? null : c.pingAllServers,
                icon: c.isPinging ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.speed_rounded)),
              IconButton(tooltip: 'Sync servers', onPressed: c.isSyncing ? null : () => c.syncServers(force: true),
                icon: c.isSyncing ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.sync_rounded)),
            ],
          ),
          body: Column(children: [
            Padding(padding: const EdgeInsets.fromLTRB(18, 4, 18, 12), child: TextField(
              controller: _search,
              onChanged: (v) => setState(() => _query = v.trim()),
              decoration: const InputDecoration(prefixIcon: Icon(Icons.search_rounded), hintText: 'Search country or server name…'),
            )),
            SizedBox(height: 42, child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 18),
              children: [
                _FilterChip(label: 'All', selected: _scope == 'ALL', onTap: () => setState(() => _scope = 'ALL')),
                _FilterChip(label: '★  Favorites', selected: _scope == 'FAVORITES', onTap: () => setState(() => _scope = 'FAVORITES')),
                _FilterChip(label: 'Recent', selected: _scope == 'RECENT', onTap: () => setState(() => _scope = 'RECENT')),
              ],
            )),
            const SizedBox(height: 8),
            Padding(padding: const EdgeInsets.symmetric(horizontal: 18), child: Row(children: [
              for (final proto in ['ALL', 'UDP', 'TCP'])
                Padding(padding: const EdgeInsets.only(right: 7), child: ChoiceChip(
                  label: Text(proto), selected: _protocolFilter == proto,
                  selectedColor: OneVpnColors.cyan.withAlpha(35), backgroundColor: OneVpnColors.surface,
                  labelStyle: TextStyle(color: _protocolFilter == proto ? OneVpnColors.cyan : OneVpnColors.textSecondary, fontWeight: FontWeight.w800, fontSize: 10),
                  side: BorderSide(color: _protocolFilter == proto ? OneVpnColors.cyan : OneVpnColors.border),
                  onSelected: (_) => setState(() => _protocolFilter = proto),
                )),
              const Spacer(),
              Text('${filtered.length} RESULTS', style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w900, letterSpacing: 1)),
            ])),
            const SizedBox(height: 6),
            Expanded(child: RefreshIndicator(
              color: OneVpnColors.cyan, backgroundColor: OneVpnColors.surface,
              onRefresh: () => c.syncServers(force: true),
              child: filtered.isEmpty ? ListView(padding: const EdgeInsets.all(30), children: [
                const SizedBox(height: 55),
                Icon(_scope == 'FAVORITES' ? Icons.star_border_rounded : Icons.travel_explore_rounded, size: 44, color: OneVpnColors.textMuted),
                const SizedBox(height: 15),
                Text(c.servers.isEmpty ? 'No VPN endpoints found' : _scope == 'FAVORITES' ? 'No favorite locations yet' : _scope == 'RECENT' ? 'No recent locations' : 'No matching locations',
                  textAlign: TextAlign.center, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 16, fontWeight: FontWeight.w800)),
                const SizedBox(height: 8),
                Text(c.servers.isEmpty ? 'Pull down to sync the configured GitHub repository.' : 'Try another search or switch the location filter.',
                  textAlign: TextAlign.center, style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 12)),
              ]) : ListView.separated(
                padding: const EdgeInsets.fromLTRB(18, 8, 18, 28), itemCount: filtered.length,
                separatorBuilder: (_, __) => const SizedBox(height: 9),
                itemBuilder: (context, index) {
                  final server = filtered[index];
                  final selected = c.selectedServer?.path == server.path;
                  return _ServerTile(server: server, selected: selected, favorite: _favorites.contains(server.path),
                    onFavorite: () => _toggleFavorite(server),
                    onTap: () async {
                      await _remember(server);
                      await c.selectServer(server, reconnectIfConnected: true);
                      if (context.mounted) Navigator.pop(context);
                    },
                  );
                },
              ),
            )),
            SafeArea(top: false, child: Padding(padding: const EdgeInsets.fromLTRB(18, 8, 18, 12), child: SizedBox(width: double.infinity, height: 48,
              child: FilledButton.icon(
                onPressed: c.servers.isEmpty || c.isPinging ? null : () async {
                  Navigator.pop(context);
                  await c.connectSmartFastest();
                },
                style: FilledButton.styleFrom(backgroundColor: OneVpnColors.cyan, foregroundColor: OneVpnColors.bgDark, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(13))),
                icon: const Icon(Icons.bolt_rounded), label: Text(c.isPinging ? 'MEASURING LATENCY…' : 'FIND FASTEST LOCATION', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 0.7)),
              ),
            ))),
          ]),
        );
      },
    );
  }
}

class _FilterChip extends StatelessWidget {
  final String label; final bool selected; final VoidCallback onTap;
  const _FilterChip({required this.label, required this.selected, required this.onTap});
  @override
  Widget build(BuildContext context) => Padding(padding: const EdgeInsets.only(right: 8), child: ChoiceChip(
    label: Text(label), selected: selected, onSelected: (_) => onTap(),
    selectedColor: OneVpnColors.cyan.withAlpha(35), backgroundColor: OneVpnColors.surface,
    side: BorderSide(color: selected ? OneVpnColors.cyan : OneVpnColors.border),
    labelStyle: TextStyle(color: selected ? OneVpnColors.cyan : OneVpnColors.textSecondary, fontSize: 11, fontWeight: FontWeight.w800),
  ));
}

class _ServerTile extends StatelessWidget {
  final VpnServer server; final bool selected; final bool favorite;
  final VoidCallback onFavorite; final VoidCallback onTap;
  const _ServerTile({required this.server, required this.selected, required this.favorite, required this.onFavorite, required this.onTap});
  Color get _latencyColor {
    final ms = server.pingMs;
    if (ms == null) return OneVpnColors.textMuted;
    if (ms < 120) return OneVpnColors.emerald;
    if (ms < 260) return OneVpnColors.amber;
    return OneVpnColors.rose;
  }
  @override
  Widget build(BuildContext context) => Material(
    color: selected ? OneVpnColors.surfaceLight : OneVpnColors.surface,
    borderRadius: BorderRadius.circular(16),
    child: InkWell(onTap: onTap, borderRadius: BorderRadius.circular(16),
      child: Container(padding: const EdgeInsets.fromLTRB(12, 12, 7, 12),
        decoration: BoxDecoration(borderRadius: BorderRadius.circular(16), border: Border.all(color: selected ? OneVpnColors.cyan : OneVpnColors.border, width: selected ? 1.3 : 1)),
        child: Row(children: [
          Container(width: 44, height: 44, alignment: Alignment.center, decoration: BoxDecoration(color: OneVpnColors.canvas, borderRadius: BorderRadius.circular(13)), child: Text(server.flag, style: const TextStyle(fontSize: 22))),
          const SizedBox(width: 11),
          Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(server.country, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 13, fontWeight: FontWeight.w800)),
            const SizedBox(height: 3),
            Text(server.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 10)),
          ])),
          const SizedBox(width: 6),
          Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
            Text(server.pingMs == null ? '—' : '${server.pingMs} ms', style: TextStyle(color: _latencyColor, fontSize: 11, fontWeight: FontWeight.w900)),
            const SizedBox(height: 4),
            Text(server.protocol, style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w800, letterSpacing: 0.7)),
          ]),
          IconButton(tooltip: favorite ? 'Remove favorite' : 'Add favorite', onPressed: onFavorite,
            icon: Icon(favorite ? Icons.star_rounded : Icons.star_outline_rounded, color: favorite ? OneVpnColors.amber : OneVpnColors.textMuted, size: 20)),
          if (selected) const Icon(Icons.check_circle_rounded, color: OneVpnColors.cyan, size: 17),
          const SizedBox(width: 5),
        ]),
      ),
    ),
  );
}
