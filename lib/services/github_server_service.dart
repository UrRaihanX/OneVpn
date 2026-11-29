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

class _BranchAttempt {
  final String branch;
  final List<VpnServer> servers;
  final bool notFound;
  final bool emptyRepo;
  final bool rateLimited;
  final bool notModified;
  final bool gotEmptyOk;
  final int? httpStatus;
  final String? etag;

  const _BranchAttempt({
    required this.branch,
    this.servers = const [],
    this.notFound = false,
    this.emptyRepo = false,
    this.rateLimited = false,
    this.notModified = false,
    this.gotEmptyOk = false,
    this.httpStatus,
    this.etag,
  });
}

class GitHubServerService {
  static const String defaultOwner = 'UrRaihanX';
  static const String defaultRepo = 'OneVpnServer';
  static const String defaultBranch = 'data';

  static const String _kServersCacheKey = 'onevpn_cached_servers_v1';
  static const String _kEtagKey = 'onevpn_github_etag_v1';
  static const String _kLastSyncKey = 'onevpn_last_sync_iso_v1';
  static const String _kOvpnPrefix = 'onevpn_ovpn_cfg_';
  static const String _kOvpnShaPrefix = 'onevpn_ovpn_sha_';

  static const String _kRepoOwnerKey = 'onevpn_repo_owner';
  static const String _kRepoNameKey = 'onevpn_repo_name';
  static const String _kRepoBranchKey = 'onevpn_repo_branch';

  static const List<String> _kMetaFiles = ['servers_meta.json', 'servers.json'];

  static final RegExp _githubSegmentRe = RegExp(r'^[A-Za-z0-9_.-]{1,100}$');
  static final RegExp _githubBranchRe = RegExp(r'^[A-Za-z0-9_./-]{1,100}$');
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

  static bool isValidGitHubBranch(String value) {
    final t = value.trim();
    return _githubBranchRe.hasMatch(t) &&
        !t.contains('..') &&
        !t.contains('//') &&
        !t.startsWith('/') &&
        !t.endsWith('/') &&
        !t.startsWith('-');
  }

  /// Raw download URL for a file on a specific branch (never hardcodes HEAD).
  static String rawFileUrl(String owner, String repo, String branch, String path) {
    final encodedPath = path.split('/').map(Uri.encodeComponent).join('/');
    return 'https://raw.githubusercontent.com/$owner/$repo/$branch/$encodedPath';
  }

  /// Makes sure a config path lives under `configs/` when only a file name is given.
  static String normalizeConfigPath(String raw) {
    var p = raw.trim();
    while (p.startsWith('/')) {
      p = p.substring(1);
    }
    if (!p.contains('/')) p = 'configs/$p';
    return p;
  }

  Future<({String owner, String repo, String branch})> getRepoConfig() async {
    final prefs = await SharedPreferences.getInstance();
    final savedOwner = prefs.getString(_kRepoOwnerKey)?.trim() ?? '';
    final savedRepo = prefs.getString(_kRepoNameKey)?.trim() ?? '';
    final savedBranch = prefs.getString(_kRepoBranchKey)?.trim() ?? '';
    return (
      owner: isValidGitHubSegment(savedOwner) ? savedOwner : defaultOwner,
      repo: isValidGitHubSegment(savedRepo) ? savedRepo : defaultRepo,
      branch: isValidGitHubBranch(savedBranch) ? savedBranch : defaultBranch,
    );
  }

  Future<void> saveRepoConfig(
    String owner,
    String repo, {
    String branch = defaultBranch,
  }) async {
    final cleanOwner = owner.trim();
    final cleanRepo = repo.trim();
    final cleanBranch = branch.trim().isEmpty ? defaultBranch : branch.trim();
    if (!isValidGitHubSegment(cleanOwner) ||
        !isValidGitHubSegment(cleanRepo) ||
        !isValidGitHubBranch(cleanBranch)) {
      throw const FormatException(
        'Invalid GitHub owner, repository or branch name. Use letters, numbers, ".", "_", "-" (and "/" in branch).',
      );
    }

    final prefs = await SharedPreferences.getInstance();
    final prevOwner = prefs.getString(_kRepoOwnerKey)?.trim() ?? defaultOwner;
    final prevRepo = prefs.getString(_kRepoNameKey)?.trim() ?? defaultRepo;
    final prevBranch = prefs.getString(_kRepoBranchKey)?.trim() ?? defaultBranch;

    await prefs.setString(_kRepoOwnerKey, cleanOwner);
    await prefs.setString(_kRepoNameKey, cleanRepo);
    await prefs.setString(_kRepoBranchKey, cleanBranch);
    await prefs.remove(_kEtagKey);

    if (prevOwner != cleanOwner || prevRepo != cleanRepo || prevBranch != cleanBranch) {
      await prefs.remove(_kServersCacheKey);
      await prefs.remove(_kLastSyncKey);
      for (final key in prefs.getKeys().toList()) {
        if (key.startsWith(_kOvpnPrefix) || key.startsWith(_kOvpnShaPrefix)) {
          await prefs.remove(key);
        }
      }
    }
  }

  /// Syncs servers from the configured branch (default `data`).
  /// 1. Fast path: `servers_meta.json` / `servers.json` via raw.githubusercontent.com
  ///    (no GitHub API rate limit).
  /// 2. Fallback: recursive Git Trees API scan for `.ovpn` blobs (ETag cached).
  /// 3. Smart branch fallback: configured branch -> `data` -> (`HEAD` when `data` is 404).
  Future<SyncResult> syncServers({bool force = false}) async {
    final prefs = await SharedPreferences.getInstance();
    final cfg = await getRepoConfig();
    final cachedList = _loadCachedServers(prefs);
    final savedEtag = force || cachedList.isEmpty ? null : prefs.getString(_kEtagKey);
    final prevPingByPath = {
      for (final s in cachedList)
        if (s.pingMs != null) s.path: s.pingMs!,
    };

    try {
      final candidates = <String>[cfg.branch];
      if (cfg.branch != defaultBranch) candidates.add(defaultBranch);
      final attempts = <_BranchAttempt>[];

      for (var idx = 0; idx < candidates.length; idx++) {
        final branch = candidates[idx];
        final attempt = await _syncBranch(
          owner: cfg.owner,
          repo: cfg.repo,
          branch: branch,
          etag: branch == cfg.branch ? savedEtag : null,
          prevPingByPath: prevPingByPath,
        );
        attempts.add(attempt);
        final now = DateTime.now();

        if (attempt.notModified && cachedList.isNotEmpty) {
          await prefs.setString(_kLastSyncKey, now.toIso8601String());
          return SyncResult(
            servers: cachedList,
            fromCache: true,
            notModified: true,
            syncedAt: now,
          );
        }

        if (attempt.servers.isNotEmpty) {
          final sorted = await _commitServers(prefs, attempt.servers, now);
          if (branch == cfg.branch && attempt.etag != null && attempt.etag!.isNotEmpty) {
            await prefs.setString(_kEtagKey, attempt.etag!);
          } else {
            await prefs.remove(_kEtagKey);
          }
          return SyncResult(
            servers: sorted,
            fromCache: false,
            notModified: false,
            syncedAt: now,
            warning: branch == cfg.branch
                ? null
                : 'No servers on branch "${cfg.branch}". Using "$branch" branch instead.',
          );
        }

        if (attempt.rateLimited) break;

        if (idx == 0 && cfg.branch == defaultBranch && attempt.notFound) {
          candidates.add('HEAD');
        }
      }

      final lastSync = _loadLastSync(prefs) ?? DateTime.now();

      if (attempts.any((a) => a.rateLimited)) {
        return SyncResult(
          servers: cachedList,
          fromCache: true,
          notModified: false,
          syncedAt: lastSync,
          warning: 'GitHub API rate limit reached. Showing cached servers; try again shortly.',
        );
      }

      final hardError = attempts.any(
        (a) => !a.notFound && !a.emptyRepo && !a.gotEmptyOk && a.httpStatus != null,
      );
      if (hardError) {
        final code = attempts.firstWhere((a) => a.httpStatus != null).httpStatus;
        return SyncResult(
          servers: cachedList,
          fromCache: true,
          notModified: false,
          syncedAt: lastSync,
          warning: 'GitHub sync returned HTTP $code. Showing cached servers.',
        );
      }

      if (attempts.every((a) => a.notFound)) {
        return SyncResult(
          servers: cachedList,
          fromCache: true,
          notModified: false,
          syncedAt: lastSync,
          warning:
              'Repository ${cfg.owner}/${cfg.repo} (branch ${cfg.branch}) not found or private. Make sure it is public.',
        );
      }

      // Repo reachable but zero .ovpn files on every tried branch.
      final emptyAt = DateTime.now();
      await prefs.setString(_kServersCacheKey, jsonEncode([]));
      await prefs.setString(_kLastSyncKey, emptyAt.toIso8601String());
      await prefs.remove(_kEtagKey);
      return SyncResult(
        servers: const [],
        fromCache: false,
        notModified: false,
        syncedAt: emptyAt,
        warning:
            'No .ovpn files found in ${cfg.owner}/${cfg.repo} (branch ${cfg.branch}). Check the Branch in Settings.',
      );
    } catch (_) {
      return SyncResult(
        servers: cachedList,
        fromCache: true,
        notModified: false,
        syncedAt: _loadLastSync(prefs) ?? DateTime.now(),
        warning: 'Offline or network timeout. Showing cached servers.',
      );
    }
  }

  Future<_BranchAttempt> _syncBranch({
    required String owner,
    required String repo,
    required String branch,
    required String? etag,
    required Map<String, int> prevPingByPath,
  }) async {
    // Fast path: metadata JSON (no GitHub API quota).
    for (final file in _kMetaFiles) {
      final fast = await _tryMetaFile(owner, repo, branch, file, prevPingByPath);
      if (fast != null && fast.isNotEmpty) {
        return _BranchAttempt(branch: branch, servers: fast);
      }
    }

    // Fallback: Git Trees API.
    final treeUri = Uri.https(
      'api.github.com',
      '/repos/$owner/$repo/git/trees/$branch',
      {'recursive': '1'},
    );
    final headers = <String, String>{
      'Accept': 'application/vnd.github+json',
      'User-Agent': 'OneVPN-Android/1.0',
      'X-GitHub-Api-Version': '2022-11-28',
    };
    if (etag != null && etag.isNotEmpty) {
      headers['If-None-Match'] = etag;
    }

    final response = await _client
        .get(treeUri, headers: headers)
        .timeout(const Duration(seconds: 15));
    final code = response.statusCode;

    if (code == 304) return _BranchAttempt(branch: branch, notModified: true);

    if (code == 200) {
      final decoded = jsonDecode(response.body) as Map<String, dynamic>;
      final tree = decoded['tree'] as List<dynamic>? ?? const [];
      final servers = <VpnServer>[];
      for (final entry in tree) {
        if (entry is! Map<String, dynamic>) continue;
        if (entry['type'] != 'blob') continue;
        final path = entry['path'] as String? ?? '';
        if (!path.toLowerCase().endsWith('.ovpn')) continue;
        servers.add(
          _parseServerMetadata(
            path: path,
            sha: entry['sha'] as String? ?? '',
            rawUrl: rawFileUrl(owner, repo, branch, path),
            prevPing: prevPingByPath[path],
          ),
        );
      }
      return _BranchAttempt(
        branch: branch,
        servers: servers,
        gotEmptyOk: servers.isEmpty,
        etag: response.headers['etag'],
      );
    }

    if ((code == 403 && response.headers['x-ratelimit-remaining'] == '0') || code == 429) {
      return _BranchAttempt(branch: branch, rateLimited: true, httpStatus: code);
    }
    if (code == 409) return _BranchAttempt(branch: branch, emptyRepo: true, httpStatus: code);
    if (code == 404) return _BranchAttempt(branch: branch, notFound: true, httpStatus: code);
    return _BranchAttempt(branch: branch, httpStatus: code);
  }

  /// Returns parsed servers, or null when the file is missing / unusable.
  /// Network-level failures are rethrown so the caller reports "offline" once.
  Future<List<VpnServer>?> _tryMetaFile(
    String owner,
    String repo,
    String branch,
    String file,
    Map<String, int> prevPingByPath,
  ) async {
    try {
      final uri = Uri.parse(rawFileUrl(owner, repo, branch, file));
      final response = await _client
          .get(uri, headers: {'User-Agent': 'OneVPN-Android/1.0'})
          .timeout(const Duration(seconds: 10));
      if (response.statusCode != 200) return null;
      return parseServersJson(
        response.body,
        owner: owner,
        repo: repo,
        branch: branch,
        prevPingByPath: prevPingByPath,
      );
    } on SocketException {
      rethrow;
    } on TimeoutException {
      rethrow;
    } on http.ClientException {
      rethrow;
    } catch (_) {
      return null;
    }
  }

  /// Parses `servers_meta.json` / `servers.json` of the OneVpnServer `data` branch.
  /// Schema: `{ last_updated_unix, servers: [ { id, ip, port, protocol, country,
  /// country_code, flag_emoji, source, config_path, config_url, ... } ] }`.
  static List<VpnServer> parseServersJson(
    String body, {
    required String owner,
    required String repo,
    required String branch,
    Map<String, int> prevPingByPath = const {},
  }) {
    final decoded = jsonDecode(body);
    List<dynamic> list;
    var version = '0';
    if (decoded is Map<String, dynamic>) {
      list = decoded['servers'] as List<dynamic>? ?? const [];
      version = (decoded['last_updated_unix'] ?? '0').toString();
    } else if (decoded is List) {
      list = decoded;
    } else {
      return const [];
    }

    final out = <VpnServer>[];
    final seen = <String>{};
    for (final e in list) {
      if (e is! Map) continue;
      final m = Map<String, dynamic>.from(e);

      final rawPath = _configPathOf(m);
      if (rawPath == null) continue;
      final path = normalizeConfigPath(rawPath);
      if (!path.toLowerCase().endsWith('.ovpn') || path.contains('..')) continue;
      if (!seen.add(path)) continue;

      final ip = (m['ip'] ?? '').toString().trim();
      final port = m['port'];
      final stem = path
          .split('/')
          .last
          .replaceAll(RegExp(r'\.ovpn$', caseSensitive: false), '')
          .replaceAll(RegExp(r'[_\-]+'), ' ')
          .trim();
      final name = ip.isEmpty ? stem : (port != null ? '$ip:$port' : ip);

      final detected = _detectCountry(path);
      final country = (m['country'] ?? '').toString().trim();
      final countryCode = (m['country_code'] ?? '').toString().trim().toUpperCase();
      final flag = (m['flag_emoji'] ?? '').toString().trim();

      final protoRaw = (m['protocol'] ?? '').toString().toLowerCase();
      final protocol = protoRaw.contains('tcp')
          ? 'TCP'
          : protoRaw.contains('udp')
              ? 'UDP'
              : _protocolFromPath(path);

      out.add(
        VpnServer(
          path: path,
          sha: version,
          name: name,
          country: country.isNotEmpty ? country : detected.name,
          countryCode: countryCode.isNotEmpty ? countryCode : detected.code,
          flag: flag.isNotEmpty ? flag : detected.flag,
          protocol: protocol,
          rawUrl: rawFileUrl(owner, repo, branch, path),
          pingMs: prevPingByPath[path],
          source: (m['source'] ?? '').toString().trim(),
        ),
      );
    }
    return out;
  }

  static String? _configPathOf(Map<String, dynamic> m) {
    for (final key in const ['config_path', 'file', 'filename', 'path']) {
      final v = m[key];
      if (v is String && v.trim().isNotEmpty) return v;
    }
    final url = m['config_url'];
    if (url is String) {
      final segs = Uri.tryParse(url)?.pathSegments ?? const <String>[];
      if (segs.isNotEmpty && segs.last.isNotEmpty) return segs.last;
    }
    return null;
  }

  static String _protocolFromPath(String path) {
    final lower = path.toLowerCase();
    if (lower.contains('tcp')) return 'TCP';
    if (lower.contains('udp')) return 'UDP';
    return 'AUTO';
  }

  /// Drops stale `.ovpn` cache entries, saves the server list, returns it sorted.
  Future<List<VpnServer>> _commitServers(
    SharedPreferences prefs,
    List<VpnServer> servers,
    DateTime now,
  ) async {
    final activePaths = <String>{};
    for (final s in servers) {
      activePaths.add(s.path);
      final cachedSha = prefs.getString('$_kOvpnShaPrefix${s.path}');
      if (cachedSha != null && cachedSha != s.sha) {
        await prefs.remove('$_kOvpnPrefix${s.path}');
        await prefs.remove('$_kOvpnShaPrefix${s.path}');
      }
    }

    for (final key in prefs.getKeys().toList()) {
      if (key.startsWith(_kOvpnPrefix)) {
        final p = key.substring(_kOvpnPrefix.length);
        if (!activePaths.contains(p)) {
          await prefs.remove(key);
          await prefs.remove('$_kOvpnShaPrefix$p');
        }
      }
    }

    final sorted = List<VpnServer>.from(servers)
      ..sort((a, b) {
        final c = a.country.compareTo(b.country);
        if (c != 0) return c;
        return a.name.compareTo(b.name);
      });

    await prefs.setString(
      _kServersCacheKey,
      jsonEncode(sorted.map((e) => e.toJson()).toList()),
    );
    await prefs.setString(_kLastSyncKey, now.toIso8601String());
    return sorted;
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
