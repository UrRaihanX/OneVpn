import 'package:flutter/material.dart';

import '../models/vpn_server.dart';
import '../services/vpn_controller.dart';
import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import '../widgets/ov_widgets.dart';

class ServerListScreen extends StatefulWidget {
  /// Called after a server was chosen so the shell can return to Connect.
  final VoidCallback onPicked;

  const ServerListScreen({super.key, required this.onPicked});

  @override
  State<ServerListScreen> createState() => _ServerListScreenState();
}

class _Entry {
  final String? header;
  final VpnServer? server;
  const _Entry.header(String this.header) : server = null;
  const _Entry.server(VpnServer this.server) : header = null;
}

class _ServerListScreenState extends State<ServerListScreen> {
  final TextEditingController _search = TextEditingController();
  String _query = '';
  String? _protocolFilter; // null => follow the saved preference
  bool _sortByPing = false;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  String _effectiveFilter(VpnController c) =>
      _protocolFilter ?? c.settings.preferredProtocol;

  List<VpnServer> _apply(VpnController c, List<VpnServer> input) {
    final proto = _effectiveFilter(c);
    final q = _query.toLowerCase();
    final out = input.where((s) {
      if (proto != 'AUTO' && s.protocol != proto) return false;
      if (q.isEmpty) return true;
      return s.name.toLowerCase().contains(q) ||
          s.country.toLowerCase().contains(q) ||
          s.countryCode.toLowerCase() == q ||
          s.path.toLowerCase().contains(q);
    }).toList();
    _sort(out);
    return out;
  }

  void _sort(List<VpnServer> list) {
    if (_sortByPing) {
      list.sort((a, b) {
        final ap = a.pingMs;
        final bp = b.pingMs;
        if (ap == null && bp == null) return a.country.compareTo(b.country);
        if (ap == null) return 1;
        if (bp == null) return -1;
        return ap.compareTo(bp);
      });
    } else {
      list.sort((a, b) {
        final byCountry = a.country.compareTo(b.country);
        return byCountry != 0 ? byCountry : a.name.compareTo(b.name);
      });
    }
  }

  List<_Entry> _entries(VpnController c) {
    final filtering = _query.isNotEmpty || _effectiveFilter(c) != 'AUTO';
    final all = _apply(c, c.servers);
    if (filtering) {
      return [
        _Entry.header('Results (${all.length})'),
        for (final s in all) _Entry.server(s),
      ];
    }

    final favs = _apply(c, c.favoriteServers);
    final favPaths = favs.map((e) => e.path).toSet();
    final recents = c.recentServers.where((s) => !favPaths.contains(s.path)).toList();

    return [
      if (favs.isNotEmpty) ...[
        const _Entry.header('Favorites'),
        for (final s in favs) _Entry.server(s),
      ],
      if (recents.isNotEmpty) ...[
        const _Entry.header('Recent'),
        for (final s in recents) _Entry.server(s),
      ],
      _Entry.header('All servers (${all.length})'),
      for (final s in all) _Entry.server(s),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final c = VpnScope.of(context);
    final t = context.ov;
    final filter = _effectiveFilter(c);
    final entries = _entries(c);
    final hasServers = c.servers.isNotEmpty;
    final noMatches =
        hasServers && entries.where((e) => e.server != null).isEmpty;

    return Column(
      children: [
        PageHeader(
          title: 'Servers',
          subtitle: hasServers
              ? '${c.servers.length} from ${c.repoLabel}'
              : 'Synced from GitHub',
          trailing: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              OvIconButton(
                icon: Icons.speed_rounded,
                tooltip: 'Measure latency',
                busy: c.isPinging,
                onPressed: hasServers ? c.pingAllServers : null,
              ),
              OvIconButton(
                icon: Icons.sync_rounded,
                tooltip: 'Sync from GitHub',
                busy: c.isSyncing,
                onPressed: () => c.syncServers(force: true),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: OvSpace.gutter),
          child: TextField(
            controller: _search,
            onChanged: (v) => setState(() => _query = v.trim()),
            textInputAction: TextInputAction.search,
            style: OvText.sans(t.text, size: 15),
            decoration: InputDecoration(
              hintText: 'Search country, code or address',
              prefixIcon: Icon(Icons.search_rounded, color: t.textFaint),
              suffixIcon: _query.isEmpty
                  ? null
                  : IconButton(
                      tooltip: 'Clear search',
                      icon: Icon(Icons.close_rounded, color: t.textDim),
                      onPressed: () {
                        _search.clear();
                        setState(() => _query = '');
                      },
                    ),
            ),
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.md,
            OvSpace.gutter,
            0,
          ),
          child: Row(
            children: [
              Expanded(
                child: OvSegmented<String>(
                  value: filter,
                  onChanged: (v) => setState(() => _protocolFilter = v),
                  options: const [
                    (value: 'AUTO', label: 'ALL'),
                    (value: 'UDP', label: 'UDP'),
                    (value: 'TCP', label: 'TCP'),
                  ],
                ),
              ),
              const SizedBox(width: OvSpace.md),
              TextButton(
                onPressed: () => setState(() => _sortByPing = !_sortByPing),
                style: TextButton.styleFrom(
                  minimumSize: const Size(OvSpace.touch, OvSpace.touch),
                  foregroundColor: t.signal,
                ),
                child: Text(
                  _sortByPing ? 'SORT: PING' : 'SORT: A-Z',
                  style: OvText.mono(t.signal,
                      size: 11, weight: FontWeight.w700, spacing: 0.8),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: OvSpace.sm),
        Expanded(
          child: RefreshIndicator(
            color: t.signal,
            backgroundColor: t.raised,
            onRefresh: () => c.syncServers(force: true),
            child: _body(c, entries, hasServers, noMatches),
          ),
        ),
      ],
    );
  }

  Widget _body(
    VpnController c,
    List<_Entry> entries,
    bool hasServers,
    bool noMatches,
  ) {
    if (!hasServers) {
      if (c.isSyncing || c.lastSyncedAt == null) {
        return ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          children: const [SkeletonRows()],
        );
      }
      return ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        children: [
          const SizedBox(height: OvSpace.xxl),
          EmptyState(
            icon: Icons.cloud_off_rounded,
            title: 'No servers found',
            body:
                'Upload .ovpn files to ${c.repoLabel}, then pull down to refresh.',
            actionLabel: 'SYNC NOW',
            onAction: () => c.syncServers(force: true),
          ),
        ],
      );
    }

    if (noMatches) {
      return ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        children: [
          const SizedBox(height: OvSpace.xxl),
          EmptyState(
            icon: Icons.search_off_rounded,
            title: 'No matching servers',
            body: 'Try a different search or switch the protocol filter.',
            actionLabel: 'CLEAR FILTERS',
            onAction: () {
              _search.clear();
              setState(() {
                _query = '';
                _protocolFilter = 'AUTO';
              });
            },
          ),
        ],
      );
    }

    return ListView.builder(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.only(bottom: OvSpace.xl),
      itemCount: entries.length,
      itemBuilder: (context, i) {
        final e = entries[i];
        if (e.header != null) {
          return SectionLabel(
            e.header!,
            padding: const EdgeInsets.fromLTRB(
              OvSpace.gutter,
              OvSpace.lg,
              OvSpace.gutter,
              OvSpace.sm,
            ),
          );
        }
        final s = e.server!;
        return _ServerRow(
          server: s,
          selected: c.selectedServer?.path == s.path,
          favorite: c.settings.isFavorite(s.path),
          onTap: () async {
            await c.selectServer(s, reconnectIfConnected: true);
            widget.onPicked();
          },
          onToggleFavorite: () => c.toggleFavorite(s),
        );
      },
    );
  }
}

class _ServerRow extends StatelessWidget {
  final VpnServer server;
  final bool selected;
  final bool favorite;
  final VoidCallback onTap;
  final VoidCallback onToggleFavorite;

  const _ServerRow({
    required this.server,
    required this.selected,
    required this.favorite,
    required this.onTap,
    required this.onToggleFavorite,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final ms = server.pingMs;
    return Semantics(
      button: true,
      selected: selected,
      label:
          '${server.country}, ${server.name}, ${server.protocol}${ms == null ? '' : ', $ms milliseconds'}',
      child: InkWell(
        onTap: onTap,
        child: Container(
          constraints: const BoxConstraints(minHeight: 64),
          decoration: BoxDecoration(
            color: selected ? t.surface : Colors.transparent,
            border: Border(
              bottom: BorderSide(color: t.line),
              left: BorderSide(
                color: selected ? t.signal : Colors.transparent,
                width: 3,
              ),
            ),
          ),
          padding: const EdgeInsets.only(
            left: OvSpace.gutter - 3,
            right: OvSpace.xs,
            top: OvSpace.sm,
            bottom: OvSpace.sm,
          ),
          child: Row(
            children: [
              Monogram(code: server.countryCode, active: selected),
              const SizedBox(width: OvSpace.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      server.country,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: OvText.sans(t.text, size: 15, weight: FontWeight.w600),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '${server.name}  ·  ${server.protocol}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: OvText.mono(t.textDim, size: 11.5),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: OvSpace.sm),
              Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  SignalBars(pingMs: ms),
                  const SizedBox(height: 3),
                  Text(
                    ms == null ? '— ms' : '$ms ms',
                    style: OvText.mono(t.textDim, size: 11),
                  ),
                ],
              ),
              IconButton(
                tooltip: favorite ? 'Remove from favorites' : 'Add to favorites',
                constraints: const BoxConstraints(
                  minWidth: OvSpace.touch,
                  minHeight: OvSpace.touch,
                ),
                onPressed: onToggleFavorite,
                icon: Icon(
                  favorite ? Icons.star_rounded : Icons.star_outline_rounded,
                  color: favorite ? t.caution : t.textFaint,
                  size: 22,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
