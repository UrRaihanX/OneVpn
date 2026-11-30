import 'package:flutter/material.dart';

import '../models/vpn_server.dart';
import '../services/vpn_controller.dart';
import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import '../widgets/ov_widgets.dart';

/// "Locations": servers grouped by country. Tap a country to expand it and
/// pick a server. Favorites and recents stay pinned above the groups.
class ServerListScreen extends StatefulWidget {
  /// Called after a server was chosen so the shell can return to Connect.
  final VoidCallback onPicked;

  const ServerListScreen({super.key, required this.onPicked});

  @override
  State<ServerListScreen> createState() => _ServerListScreenState();
}

class _Group {
  final String country;
  final String code;
  final String flag;
  final List<VpnServer> servers;
  const _Group(this.country, this.code, this.flag, this.servers);

  int? get bestPing {
    int? best;
    for (final s in servers) {
      final p = s.pingMs;
      if (p != null && (best == null || p < best)) best = p;
    }
    return best;
  }
}

enum _Kind { header, group, flat }

class _Item {
  final _Kind kind;
  final String? header;
  final _Group? group;
  final VpnServer? server;
  const _Item.header(String this.header)
      : kind = _Kind.header,
        group = null,
        server = null;
  const _Item.group(_Group this.group)
      : kind = _Kind.group,
        header = null,
        server = null;
  const _Item.flat(VpnServer this.server)
      : kind = _Kind.flat,
        header = null,
        group = null;
}

class _ServerListScreenState extends State<ServerListScreen> {
  final TextEditingController _search = TextEditingController();
  String _query = '';
  String? _protocolFilter; // null => follow the saved preference
  final Set<String> _expanded = {};
  bool _seededExpanded = false;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  String _effectiveFilter(VpnController c) =>
      _protocolFilter ?? c.settings.preferredProtocol;

  bool _matches(VpnController c, VpnServer s) {
    final proto = _effectiveFilter(c);
    if (proto != 'AUTO' && s.protocol != proto) return false;
    if (_query.isEmpty) return true;
    final q = _query.toLowerCase();
    return s.name.toLowerCase().contains(q) ||
        s.country.toLowerCase().contains(q) ||
        s.countryCode.toLowerCase() == q ||
        s.path.toLowerCase().contains(q);
  }

  int _byPingThenName(VpnServer a, VpnServer b) {
    final ap = a.pingMs;
    final bp = b.pingMs;
    if (ap != null && bp != null && ap != bp) return ap.compareTo(bp);
    if (ap == null && bp != null) return 1;
    if (ap != null && bp == null) return -1;
    return a.name.compareTo(b.name);
  }

  List<_Group> _groups(VpnController c) {
    final map = <String, List<VpnServer>>{};
    for (final s in c.servers) {
      if (!_matches(c, s)) continue;
      map.putIfAbsent(s.country, () => []).add(s);
    }
    final groups = <_Group>[];
    for (final e in map.entries) {
      final list = e.value..sort(_byPingThenName);
      groups.add(_Group(e.key, list.first.countryCode, list.first.flag, list));
    }
    groups.sort((a, b) => a.country.compareTo(b.country));
    return groups;
  }

  List<_Item> _items(VpnController c, List<_Group> groups) {
    final filtering = _query.isNotEmpty;
    final favs = filtering
        ? <VpnServer>[]
        : (c.favoriteServers.where((s) => _matches(c, s)).toList()
          ..sort(_byPingThenName));
    final favPaths = favs.map((e) => e.path).toSet();
    final recents = filtering
        ? <VpnServer>[]
        : c.recentServers
            .where((s) => _matches(c, s) && !favPaths.contains(s.path))
            .toList();

    return [
      if (favs.isNotEmpty) ...[
        const _Item.header('Favorites'),
        for (final s in favs) _Item.flat(s),
      ],
      if (recents.isNotEmpty) ...[
        const _Item.header('Recent'),
        for (final s in recents) _Item.flat(s),
      ],
      _Item.header(
          filtering ? 'Results (${groups.length})' : 'All locations (${groups.length})'),
      for (final g in groups) _Item.group(g),
    ];
  }

  bool _isOpen(_Group g) => _query.isNotEmpty || _expanded.contains(g.country);

  void _toggle(_Group g) {
    if (_query.isNotEmpty) return; // search keeps matches open
    setState(() {
      if (!_expanded.add(g.country)) _expanded.remove(g.country);
    });
  }

  Duration _dur(BuildContext context, Duration d) =>
      MediaQuery.of(context).disableAnimations ? Duration.zero : d;

  @override
  Widget build(BuildContext context) {
    final c = VpnScope.of(context);
    final t = context.ov;
    final filter = _effectiveFilter(c);
    final groups = _groups(c);
    final items = _items(c, groups);
    final hasServers = c.servers.isNotEmpty;
    final noMatches = hasServers && groups.isEmpty;

    // Look up cities (cached, deduplicated) for rows that are or may be shown.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      final wanted = <VpnServer>[
        for (final it in items)
          if (it.kind == _Kind.flat) it.server!,
        for (final g in groups)
          if (_isOpen(g)) ...g.servers,
      ];
      c.resolveCities(wanted.take(60));
    });

    // Open the country of the selected server the first time we have data.
    if (!_seededExpanded && c.selectedServer != null) {
      _expanded.add(c.selectedServer!.country);
      _seededExpanded = true;
    }

    return Column(
      children: [
        PageHeader(
          title: 'Locations',
          subtitle: hasServers
              ? '${c.servers.length} servers in ${c.servers.map((s) => s.country).toSet().length} countries'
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
              hintText: 'Search for locations',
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
        const SizedBox(height: OvSpace.sm),
        Expanded(
          child: RefreshIndicator(
            color: t.signal,
            backgroundColor: t.raised,
            onRefresh: () => c.syncServers(force: true),
            child: _body(c, items, hasServers, noMatches),
          ),
        ),
      ],
    );
  }

  Widget _body(
    VpnController c,
    List<_Item> items,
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
            title: 'No locations found',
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
            title: 'No matching locations',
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

    Future<void> pick(VpnServer s) async {
      await c.selectServer(s, reconnectIfConnected: true);
      widget.onPicked();
    }

    return ListView.builder(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.only(bottom: OvSpace.xl),
      itemCount: items.length,
      itemBuilder: (context, i) {
        final it = items[i];
        switch (it.kind) {
          case _Kind.header:
            return SectionLabel(
              it.header!,
              padding: const EdgeInsets.fromLTRB(
                OvSpace.gutter,
                OvSpace.lg,
                OvSpace.gutter,
                OvSpace.sm,
              ),
            );
          case _Kind.flat:
            final s = it.server!;
            return Padding(
              padding: const EdgeInsets.fromLTRB(
                OvSpace.gutter,
                0,
                OvSpace.gutter,
                OvSpace.sm,
              ),
              child: _Panel(
                selected: c.selectedServer?.path == s.path,
                child: _ServerTile(
                  server: s,
                  city: c.cityOf(s),
                  showCountry: true,
                  selected: c.selectedServer?.path == s.path,
                  favorite: c.settings.isFavorite(s.path),
                  onTap: () => pick(s),
                  onToggleFavorite: () => c.toggleFavorite(s),
                ),
              ),
            );
          case _Kind.group:
            final g = it.group!;
            final open = _isOpen(g);
            final hasSelected =
                g.servers.any((s) => s.path == c.selectedServer?.path);
            return _Reveal(
              // Only the first screenful animates in, and only once per build.
              index: i,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(
                  OvSpace.gutter,
                  0,
                  OvSpace.gutter,
                  OvSpace.sm,
                ),
                child: _Panel(
                  selected: hasSelected,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      _GroupHeader(
                        group: g,
                        open: open,
                        hasSelected: hasSelected,
                        duration: _dur(context, OvMotion.base),
                        onTap: () => _toggle(g),
                      ),
                      AnimatedSize(
                        duration: _dur(context, OvMotion.base),
                        curve: OvMotion.curve,
                        alignment: Alignment.topCenter,
                        child: open
                            ? Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  for (var k = 0; k < g.servers.length; k++)
                                    _StaggerIn(
                                      key: ValueKey('${g.country}/${g.servers[k].path}'),
                                      delay: _dur(
                                        context,
                                        Duration(milliseconds: 35 * (k > 8 ? 8 : k)),
                                      ),
                                      duration: _dur(context, OvMotion.base),
                                      child: _ServerTile(
                                        server: g.servers[k],
                                        city: c.cityOf(g.servers[k]),
                                        showCountry: false,
                                        selected: c.selectedServer?.path ==
                                            g.servers[k].path,
                                        favorite:
                                            c.settings.isFavorite(g.servers[k].path),
                                        onTap: () => pick(g.servers[k]),
                                        onToggleFavorite: () =>
                                            c.toggleFavorite(g.servers[k]),
                                      ),
                                    ),
                                ],
                              )
                            : const SizedBox(width: double.infinity),
                      ),
                    ],
                  ),
                ),
              ),
            );
        }
      },
    );
  }
}

// ---------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------

class _Panel extends StatelessWidget {
  final bool selected;
  final Widget child;
  const _Panel({required this.selected, required this.child});

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return AnimatedContainer(
      duration: OvMotion.base,
      curve: OvMotion.curve,
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        color: t.surface,
        borderRadius: OvRadius.mdAll,
        border: Border.all(color: selected ? t.signal.withAlpha(150) : t.line),
      ),
      child: child,
    );
  }
}

class _FlagBadge extends StatelessWidget {
  final String flag;
  final String code;
  const _FlagBadge({required this.flag, required this.code});

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    // Just the flag: no circle, no border.
    return SizedBox(
      width: 40,
      height: 40,
      child: Center(
        child: flag.isEmpty
            ? Text(code,
                style: OvText.mono(t.text, size: 13, weight: FontWeight.w700))
            : ExcludeSemantics(
                child: Text(flag, style: const TextStyle(fontSize: 30, height: 1.1)),
              ),
      ),
    );
  }
}

class _GroupHeader extends StatelessWidget {
  final _Group group;
  final bool open;
  final bool hasSelected;
  final Duration duration;
  final VoidCallback onTap;

  const _GroupHeader({
    required this.group,
    required this.open,
    required this.hasSelected,
    required this.duration,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final n = group.servers.length;
    final best = group.bestPing;
    return Semantics(
      button: true,
      expanded: open,
      label: '${group.country}, $n ${n == 1 ? 'server' : 'servers'}',
      child: InkWell(
        onTap: onTap,
        child: Container(
          constraints: const BoxConstraints(minHeight: 64),
          padding: const EdgeInsets.symmetric(
            horizontal: OvSpace.lg,
            vertical: OvSpace.sm,
          ),
          child: Row(
            children: [
              _FlagBadge(flag: group.flag, code: group.code),
              const SizedBox(width: OvSpace.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      group.country,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: OvText.sans(
                        hasSelected ? t.signal : t.text,
                        size: 16,
                        weight: FontWeight.w600,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '$n ${n == 1 ? 'server' : 'servers'}'
                      '${best == null ? '' : '  ·  best $best ms'}',
                      style: OvText.mono(t.textDim, size: 11.5),
                    ),
                  ],
                ),
              ),
              AnimatedRotation(
                turns: open ? 0.5 : 0,
                duration: duration,
                curve: OvMotion.curve,
                child: Icon(Icons.keyboard_arrow_down_rounded,
                    color: open ? t.signal : t.textDim, size: 26),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ServerTile extends StatelessWidget {
  final VpnServer server;
  final String? city;
  final bool showCountry;
  final bool selected;
  final bool favorite;
  final VoidCallback onTap;
  final VoidCallback onToggleFavorite;

  const _ServerTile({
    required this.server,
    required this.city,
    required this.showCountry,
    required this.selected,
    required this.favorite,
    required this.onTap,
    required this.onToggleFavorite,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final ms = server.pingMs;
    final title = city ?? server.country;
    return Semantics(
      button: true,
      selected: selected,
      label:
          '$title, ${server.country}, ${server.host}, ${server.protocol}${ms == null ? '' : ', $ms milliseconds'}',
      child: InkWell(
        onTap: onTap,
        child: Container(
          constraints: const BoxConstraints(minHeight: 76),
          decoration: BoxDecoration(
            color: selected ? t.raised : Colors.transparent,
            border: Border(
              top: showCountry ? BorderSide.none : BorderSide(color: t.line),
              left: BorderSide(
                color: selected ? t.signal : Colors.transparent,
                width: 3,
              ),
            ),
          ),
          padding: const EdgeInsets.only(
            left: OvSpace.lg - 3,
            right: OvSpace.xs,
            top: OvSpace.sm,
            bottom: OvSpace.sm,
          ),
          child: Row(
            children: [
              _FlagBadge(flag: server.flag, code: server.countryCode),
              const SizedBox(width: OvSpace.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    AnimatedSwitcher(
                      duration: OvMotion.base,
                      child: Text(
                        title,
                        key: ValueKey(title),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: OvText.sans(
                          selected ? t.signal : t.text,
                          size: 15,
                          weight: FontWeight.w600,
                        ),
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      server.host,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: OvText.mono(t.text, size: 12),
                    ),
                    const SizedBox(height: 1),
                    Text(
                      showCountry
                          ? '${server.protocol}  ·  ${server.country}'
                          : server.protocol,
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
                icon: AnimatedSwitcher(
                  duration: OvMotion.fast,
                  transitionBuilder: (child, anim) =>
                      ScaleTransition(scale: anim, child: child),
                  child: Icon(
                    favorite ? Icons.star_rounded : Icons.star_outline_rounded,
                    key: ValueKey(favorite),
                    color: favorite ? t.caution : t.textFaint,
                    size: 22,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Fade + rise, once, when the widget first appears.
class _StaggerIn extends StatelessWidget {
  final Duration delay;
  final Duration duration;
  final Widget child;
  const _StaggerIn({
    super.key,
    required this.delay,
    required this.duration,
    required this.child,
  });

  @override
  Widget build(BuildContext context) {
    if (duration == Duration.zero) return child;
    final total = delay + duration;
    final start = delay.inMilliseconds / total.inMilliseconds;
    return TweenAnimationBuilder<double>(
      tween: Tween(begin: 0, end: 1),
      duration: total,
      curve: Interval(start, 1, curve: OvMotion.curve),
      builder: (context, v, child) => Opacity(
        opacity: v,
        child: Transform.translate(offset: Offset(0, (1 - v) * 10), child: child),
      ),
      child: child,
    );
  }
}

/// Intro for the first few list rows. Rows further down are built while
/// scrolling and must not re-animate every time they come back into view.
class _Reveal extends StatelessWidget {
  final int index;
  final Widget child;
  const _Reveal({required this.index, required this.child});

  @override
  Widget build(BuildContext context) {
    if (index > 9 || MediaQuery.of(context).disableAnimations) return child;
    return _StaggerIn(
      delay: Duration(milliseconds: 40 * index),
      duration: OvMotion.slow,
      child: child,
    );
  }
}
