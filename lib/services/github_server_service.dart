import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import '../models/vpn_server.dart';

class SyncResult {
  final List<VpnServer> servers;
  final bool fromCache;
  final bool notModified;
  final DateTime syncedAt;
  final String? warning;

  const SyncResult({
    required this.servers,
    required this.fromCache,
    required this.notModified,
    required this.syncedAt,
    this.warning,
  });
}

class GitHubServerService {
  static const String defaultOwner = 'UrRaihanX';
  static const String defaultRepo = 'OneVpnServer';

  static const String _kServersCacheKey = 'onevpn_cached_servers_v1';
  static const String _kEtagKey = 'onevpn_github_etag_v1';
  static const String _kLastSyncKey = 'onevpn_last_sync_iso_v1';
  static const String _kOvpnPrefix = 'onevpn_ovpn_cfg_';
  static const String _kOvpnShaPrefix = 'onevpn_ovpn_sha_';

  static const String _kRepoOwnerKey = 'onevpn_repo_owner';
  static const String _kRepoNameKey = 'onevpn_repo_name';

  static final RegExp _githubSegmentRe = RegExp(r'^[A-Za-z0-9_.-]{1,100}$');
  static final RegExp _dangerousDirectiveRe = RegExp(
    r'^\s*(script-security|up|down|ipchange|route-up|route-pre-down|client-connect|client-disconnect|learn-address|auth-user-pass-verify|tls-verify|plugin)\b',
    caseSensitive: false,
  );

  final http.Client _client;

  GitHubServerService({http.Client? client}) : _client = client ?? http.Client();

  void dispose() {
    _client.close();
  }

  static bool isValidGitHubSegment(String value) {
    final trimmed = value.trim();
    return _githubSegmentRe.hasMatch(trimmed) && trimmed != '.' && trimmed != '..';
  }

  Future<({String owner, String repo})> getRepoConfig() async {
    final prefs = await SharedPreferences.getInstance();
    final savedOwner = prefs.getString(_kRepoOwnerKey)?.trim() ?? '';
    final savedRepo = prefs.getString(_kRepoNameKey)?.trim() ?? '';
    return (
      owner: isValidGitHubSegment(savedOwner) ? savedOwner : defaultOwner,
      repo: isValidGitHubSegment(savedRepo) ? savedRepo : defaultRepo,
    );
  }

  Future<void> saveRepoConfig(String owner, String repo) async {
    final cleanOwner = owner.trim();
    final cleanRepo = repo.trim();
    if (!isValidGitHubSegment(cleanOwner) || !isValidGitHubSegment(cleanRepo)) {
      throw const FormatException(
        'Invalid GitHub owner or repository name. Use letters, numbers, ".", "_", or "-".',
      );
    }

    final prefs = await SharedPreferences.getInstance();
    final prevOwner = prefs.getString(_kRepoOwnerKey)?.trim();
    final prevRepo = prefs.getString(_kRepoNameKey)?.trim();

    await prefs.setString(_kRepoOwnerKey, cleanOwner);
    await prefs.setString(_kRepoNameKey, cleanRepo);
    await prefs.remove(_kEtagKey);

    if (prevOwner != cleanOwner || prevRepo != cleanRepo) {
      await prefs.remove(_kServersCacheKey);
      await prefs.remove(_kLastSyncKey);
      for (final key in prefs.getKeys().toList()) {
        if (key.startsWith(_kOvpnPrefix) || key.startsWith(_kOvpnShaPrefix)) {
          await prefs.remove(key);
        }
      }
    }
  }

  /// Syncs all `.ovpn` files from the GitHub repository using the recursive Git Trees API.
  /// - Automatically adds newly uploaded `.ovpn` files (root or any subfolder)
  /// - Automatically invalidates cached `.ovpn` content when a file's Git SHA changes
  /// - Automatically removes deleted `.ovpn` files from local storage and UI
  Future<SyncResult> syncServers({bool force = false}) async {
    final prefs = await SharedPreferences.getInstance();
    final repoCfg = await getRepoConfig();
    final cachedList = _loadCachedServers(prefs);
    final savedEtag = force ? null : prefs.getString(_kEtagKey);

    final treeUri = Uri.https(
      'api.github.com',
      '/repos/${repoCfg.owner}/${repoCfg.repo}/git/trees/HEAD',
      {'recursive': '1'},
    );

    final headers = <String, String>{
      'Accept': 'application/vnd.github+json',
      'User-Agent': 'OneVPN-Android/1.0',
      'X-GitHub-Api-Version': '2022-11-28',
    };
    if (savedEtag != null && savedEtag.isNotEmpty) {
      headers['If-None-Match'] = savedEtag;
    }

    try {
      final response = await _client
          .get(treeUri, headers: headers)
          .timeout(const Duration(seconds: 15));

      final now = DateTime.now();

      if (response.statusCode == 304 && cachedList.isNotEmpty) {
        await prefs.setString(_kLastSyncKey, now.toIso8601String());
        return SyncResult(
          servers: cachedList,
          fromCache: true,
          notModified: true,
          syncedAt: now,
        );
      }

      if (response.statusCode == 200) {
        final decoded = jsonDecode(response.body) as Map<String, dynamic>;
        final tree = (decoded['tree'] as List<dynamic>? ?? []);

        final prevPingByPath = {
          for (final s in cachedList)
            if (s.pingMs != null) s.path: s.pingMs!,
        };

        final freshServers = <VpnServer>[];
        final activePaths = <String>{};

        for (final entry in tree) {
          if (entry is! Map<String, dynamic>) continue;
          if (entry['type'] != 'blob') continue;
          final path = entry['path'] as String? ?? '';
          if (!path.toLowerCase().endsWith('.ovpn')) continue;

          final sha = entry['sha'] as String? ?? '';
          activePaths.add(path);

          // If the file SHA changed, purge old cached config so updated .ovpn is fetched fresh
          final cachedSha = prefs.getString('$_kOvpnShaPrefix$path');
          if (cachedSha != null && cachedSha != sha) {
            await prefs.remove('$_kOvpnPrefix$path');
            await prefs.remove('$_kOvpnShaPrefix$path');
          }

          final encodedPath = path.split('/').map(Uri.encodeComponent).join('/');
          final rawUrl =
              'https://raw.githubusercontent.com/${repoCfg.owner}/${repoCfg.repo}/HEAD/$encodedPath';

          final parsed = _parseServerMetadata(
            path: path,
            sha: sha,
            rawUrl: rawUrl,
            prevPing: prevPingByPath[path],
          );
          freshServers.add(parsed);
        }

        // Remove deleted servers from local .ovpn cache
        for (final key in prefs.getKeys().toList()) {
          if (key.startsWith(_kOvpnPrefix)) {
            final p = key.substring(_kOvpnPrefix.length);
            if (!activePaths.contains(p)) {
              await prefs.remove(key);
              await prefs.remove('$_kOvpnShaPrefix$p');
            }
          }
        }

        freshServers.sort((a, b) {
          final c = a.country.compareTo(b.country);
          if (c != 0) return c;
          return a.name.compareTo(b.name);
        });

        await prefs.setString(
          _kServersCacheKey,
          jsonEncode(freshServers.map((e) => e.toJson()).toList()),
        );
        final newEtag = response.headers['etag'];
        if (newEtag != null && newEtag.isNotEmpty) {
          await prefs.setString(_kEtagKey, newEtag);
        }
        await prefs.setString(_kLastSyncKey, now.toIso8601String());

        return SyncResult(
          servers: freshServers,
          fromCache: false,
          notModified: false,
          syncedAt: now,
        );
      }

      if (response.statusCode == 403 &&
          response.headers['x-ratelimit-remaining'] == '0') {
        return SyncResult(
          servers: cachedList,
          fromCache: true,
          notModified: false,
          syncedAt: _loadLastSync(prefs) ?? now,
          warning: 'GitHub API rate limit reached. Showing cached servers; try again shortly.',
        );
      }

      // Repo might be empty (409) or not found (404)
      if (response.statusCode == 409) {
        await prefs.setString(_kServersCacheKey, jsonEncode([]));
        return SyncResult(
          servers: const [],
          fromCache: false,
          notModified: false,
          syncedAt: now,
          warning: 'Repository is currently empty. Upload .ovpn files to GitHub.',
        );
      }

      if (response.statusCode == 404) {
        return SyncResult(
          servers: cachedList,
          fromCache: true,
          notModified: false,
          syncedAt: _loadLastSync(prefs) ?? now,
          warning:
              'Repository ${repoCfg.owner}/${repoCfg.repo} not found or private. Make sure it is public.',
        );
      }

      return SyncResult(
        servers: cachedList,
        fromCache: true,
        notModified: false,
        syncedAt: _loadLastSync(prefs) ?? now,
        warning: 'GitHub sync returned HTTP ${response.statusCode}. Showing cached servers.',
      );
    } catch (e) {
      return SyncResult(
        servers: cachedList,
        fromCache: true,
        notModified: false,
        syncedAt: _loadLastSync(prefs) ?? DateTime.now(),
        warning: 'Offline or network timeout. Showing cached servers.',
      );
    }
  }

  /// Downloads (or returns SHA-verified cached) `.ovpn` file content, strips dangerous
  /// script directives, validates the remote endpoint, and applies cipher compatibility guards.
  Future<String> fetchOvpnConfig(VpnServer server) async {
    final prefs = await SharedPreferences.getInstance();
    final cachedSha = prefs.getString('$_kOvpnShaPrefix${server.path}');
    final cachedCfg = prefs.getString('$_kOvpnPrefix${server.path}');

    if (cachedCfg != null && cachedCfg.isNotEmpty && cachedSha == server.sha) {
      return cachedCfg;
    }

    // Add ?sha= query param to bypass any stale HTTP/CDN cache when file is edited
    final uri = Uri.parse('${server.rawUrl}?sha=${server.sha}');
    final response = await _client
        .get(uri, headers: {'User-Agent': 'OneVPN-Android/1.0'})
        .timeout(const Duration(seconds: 20));

    if (response.statusCode != 200 || response.body.trim().isEmpty) {
      throw Exception('Failed to download ${server.name} (HTTP ${response.statusCode})');
    }

    final prepared = sanitizeAndPrepareOvpn(response.body);
    await prefs.setString('$_kOvpnPrefix${server.path}', prepared);
    await prefs.setString('$_kOvpnShaPrefix${server.path}', server.sha);
    return prepared;
  }

  /// Measures latency to the server's remote endpoint.
  /// Uses direct TCP handshake for TCP profiles; for UDP profiles attempts the
  /// configured port first and falls back to host TCP 443/80 reachability so UDP
  /// servers are not systematically excluded from Smart Fastest.
  Future<int?> measureServerPing(VpnServer server) async {
    try {
      final config = await fetchOvpnConfig(server);
      final remote = extractRemoteEndpoint(config);
      if (remote == null) return null;

      final proto = extractProtocolFromConfig(config, server.protocol);
      final directRtt = await _tcpProbe(remote.host, remote.port);
      if (directRtt != null) return directRtt;

      if (proto == 'UDP') {
        for (final fallbackPort in const [443, 80]) {
          if (fallbackPort == remote.port) continue;
          final rtt = await _tcpProbe(
            remote.host,
            fallbackPort,
            timeout: const Duration(milliseconds: 1500),
          );
          if (rtt != null) return rtt;
        }
      }
      return null;
    } catch (_) {
      return null;
    }
  }

  Future<int?> _tcpProbe(
    String host,
    int port, {
    Duration timeout = const Duration(seconds: 3),
  }) async {
    try {
      final sw = Stopwatch()..start();
      final socket = await Socket.connect(host, port, timeout: timeout);
      sw.stop();
      socket.destroy();
      return sw.elapsedMilliseconds;
    } catch (_) {
      return null;
    }
  }

  static ({String host, int port})? extractRemoteEndpoint(String ovpnContent) {
    final regex = RegExp(r'^remote\s+([^\s#;]+)\s+(\d+)', multiLine: true);
    final match = regex.firstMatch(ovpnContent);
    if (match == null) return null;
    final host = match.group(1);
    final port = int.tryParse(match.group(2) ?? '');
    if (host == null || port == null || port <= 0 || port > 65535) return null;
    return (host: host, port: port);
  }

  static String extractProtocolFromConfig(String ovpnContent, String fallback) {
    final lower = ovpnContent.toLowerCase();
    if (RegExp(r'^proto\s+tcp', multiLine: true).hasMatch(lower)) return 'TCP';
    if (RegExp(r'^proto\s+udp', multiLine: true).hasMatch(lower)) return 'UDP';
    return fallback;
  }

  static bool requiresAuthUserPass(String ovpnContent) {
    return RegExp(r'^auth-user-pass\b', multiLine: true).hasMatch(ovpnContent);
  }

  /// Strips potentially dangerous script/plugin execution directives, verifies a
  /// `remote` entry exists, and appends modern cipher negotiation without
  /// unconditionally weakening security with BF-CBC.
  static String sanitizeAndPrepareOvpn(String raw) {
    final normalized = raw.replaceAll('\r\n', '\n').replaceAll('\r', '\n');
    final safeLines = <String>[];
    var inInlineBlock = false;

    for (final line in normalized.split('\n')) {
      final trimmed = line.trim();
      if (trimmed.startsWith('<') && !trimmed.startsWith('</') && trimmed.endsWith('>')) {
        inInlineBlock = true;
        safeLines.add(line);
        continue;
      }
      if (trimmed.startsWith('</') && trimmed.endsWith('>')) {
        inInlineBlock = false;
        safeLines.add(line);
        continue;
      }
      if (!inInlineBlock && _dangerousDirectiveRe.hasMatch(line)) {
        continue;
      }
      safeLines.add(line);
    }

    var cfg = safeLines.join('\n').trim();
    if (extractRemoteEndpoint(cfg) == null) {
      throw const FormatException('Invalid .ovpn configuration: missing valid remote host/port.');
    }

    final lower = cfg.toLowerCase();
    if (!lower.contains('data-ciphers')) {
      final needsLegacyBlowfish = RegExp(r'^cipher\s+bf-cbc\b', multiLine: true).hasMatch(lower);
      final ciphers = needsLegacyBlowfish
          ? 'AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-128-CBC:AES-256-CBC:BF-CBC'
          : 'AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-128-CBC:AES-256-CBC';
      final fallback = needsLegacyBlowfish ? 'BF-CBC' : 'AES-128-CBC';
      cfg = '$cfg\ndata-ciphers $ciphers\ndata-ciphers-fallback $fallback\n';
    }
    return cfg;
  }

  List<VpnServer> _loadCachedServers(SharedPreferences prefs) {
    final raw = prefs.getString(_kServersCacheKey);
    if (raw == null || raw.isEmpty) return const [];
    try {
      final list = jsonDecode(raw) as List<dynamic>;
      return list
          .whereType<Map<String, dynamic>>()
          .map(VpnServer.fromJson)
          .toList();
    } catch (_) {
      return const [];
    }
  }

  DateTime? _loadLastSync(SharedPreferences prefs) {
    final iso = prefs.getString(_kLastSyncKey);
    if (iso == null) return null;
    return DateTime.tryParse(iso);
  }

  static VpnServer _parseServerMetadata({
    required String path,
    required String sha,
    required String rawUrl,
    int? prevPing,
  }) {
    final fileName = path.split('/').last;
    final stem = fileName.replaceAll(RegExp(r'\.ovpn$', caseSensitive: false), '');
    final lowerAll = path.toLowerCase();

    String protocol = 'AUTO';
    if (lowerAll.contains('tcp')) {
      protocol = 'TCP';
    } else if (lowerAll.contains('udp')) {
      protocol = 'UDP';
    }

    final countryInfo = _detectCountry(path);
    final prettyName = stem
        .replaceAll(RegExp(r'[_\-]+'), ' ')
        .replaceAll(RegExp(r'\s+'), ' ')
        .trim();

    return VpnServer(
      path: path,
      sha: sha,
      name: prettyName.isEmpty ? fileName : prettyName,
      country: countryInfo.name,
      countryCode: countryInfo.code,
      flag: countryInfo.flag,
      protocol: protocol,
      rawUrl: rawUrl,
      pingMs: prevPing,
    );
  }

  static ({String code, String name, String flag}) _detectCountry(String path) {
    final lower = path.toLowerCase();
    final tokens = lower
        .replaceAll(RegExp(r'[^a-z0-9]+'), ' ')
        .trim()
        .split(' ')
        .where((t) => t.isNotEmpty)
        .toSet();

    for (final entry in _countryCatalog) {
      for (final kw in entry.keywords) {
        if (kw.length <= 2) {
          if (tokens.contains(kw)) {
            return (code: entry.code, name: entry.name, flag: entry.flag);
          }
        } else if (lower.contains(kw)) {
          return (code: entry.code, name: entry.name, flag: entry.flag);
        }
      }
    }
    return (code: 'UN', name: 'Global Server', flag: '🌐');
  }

  static const List<({String code, String name, String flag, List<String> keywords})>
      _countryCatalog = [
    (code: 'US', name: 'United States', flag: '🇺🇸', keywords: ['us', 'usa', 'united states', 'america', 'newyork', 'dallas', 'miami', 'losangeles', 'chicago']),
    (code: 'SG', name: 'Singapore', flag: '🇸🇬', keywords: ['sg', 'singapore']),
    (code: 'JP', name: 'Japan', flag: '🇯🇵', keywords: ['jp', 'japan', 'tokyo', 'osaka']),
    (code: 'GB', name: 'United Kingdom', flag: '🇬🇧', keywords: ['uk', 'gb', 'britain', 'england', 'london']),
    (code: 'DE', name: 'Germany', flag: '🇩🇪', keywords: ['de', 'germany', 'frankfurt', 'berlin', 'munich']),
    (code: 'NL', name: 'Netherlands', flag: '🇳🇱', keywords: ['nl', 'netherlands', 'holland', 'amsterdam']),
    (code: 'FR', name: 'France', flag: '🇫🇷', keywords: ['fr', 'france', 'paris']),
    (code: 'CA', name: 'Canada', flag: '🇨🇦', keywords: ['ca', 'canada', 'toronto', 'montreal', 'vancouver']),
    (code: 'AU', name: 'Australia', flag: '🇦🇺', keywords: ['au', 'australia', 'sydney', 'melbourne']),
    (code: 'IN', name: 'India', flag: '🇮🇳', keywords: ['in', 'india', 'mumbai', 'bangalore', 'delhi']),
    (code: 'BD', name: 'Bangladesh', flag: '🇧🇩', keywords: ['bd', 'bangladesh', 'dhaka']),
    (code: 'KR', name: 'South Korea', flag: '🇰🇷', keywords: ['kr', 'korea', 'seoul']),
    (code: 'HK', name: 'Hong Kong', flag: '🇭🇰', keywords: ['hk', 'hongkong', 'hong kong']),
    (code: 'TW', name: 'Taiwan', flag: '🇹🇼', keywords: ['tw', 'taiwan', 'taipei']),
    (code: 'CH', name: 'Switzerland', flag: '🇨🇭', keywords: ['ch', 'switzerland', 'zurich']),
    (code: 'SE', name: 'Sweden', flag: '🇸🇪', keywords: ['se', 'sweden', 'stockholm']),
    (code: 'NO', name: 'Norway', flag: '🇳🇴', keywords: ['no', 'norway', 'oslo']),
    (code: 'FI', name: 'Finland', flag: '🇫🇮', keywords: ['fi', 'finland', 'helsinki']),
    (code: 'IT', name: 'Italy', flag: '🇮🇹', keywords: ['it', 'italy', 'milan', 'rome']),
    (code: 'ES', name: 'Spain', flag: '🇪🇸', keywords: ['es', 'spain', 'madrid']),
    (code: 'PL', name: 'Poland', flag: '🇵🇱', keywords: ['pl', 'poland', 'warsaw']),
    (code: 'BR', name: 'Brazil', flag: '🇧🇷', keywords: ['br', 'brazil', 'saopaulo']),
    (code: 'TR', name: 'Turkey', flag: '🇹🇷', keywords: ['tr', 'turkey', 'istanbul']),
    (code: 'RU', name: 'Russia', flag: '🇷🇺', keywords: ['ru', 'russia', 'moscow']),
    (code: 'ID', name: 'Indonesia', flag: '🇮🇩', keywords: ['id', 'indonesia', 'jakarta']),
    (code: 'MY', name: 'Malaysia', flag: '🇲🇾', keywords: ['my', 'malaysia', 'kualalumpur']),
    (code: 'TH', name: 'Thailand', flag: '🇹🇭', keywords: ['th', 'thailand', 'bangkok']),
    (code: 'VN', name: 'Vietnam', flag: '🇻🇳', keywords: ['vn', 'vietnam', 'hanoi']),
    (code: 'AE', name: 'UAE', flag: '🇦🇪', keywords: ['ae', 'uae', 'dubai']),
    (code: 'RO', name: 'Romania', flag: '🇷🇴', keywords: ['ro', 'romania', 'bucharest']),
  ];
}
