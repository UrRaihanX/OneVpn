import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:openvpn_flutter/openvpn_flutter.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/vpn_server.dart';
import 'app_settings.dart';
import 'geo_service.dart';
import 'github_server_service.dart';
import 'ovpn_tuning.dart';

/// Why the last connection attempt failed. Drives which recovery actions the
/// UI offers.
enum ErrorKind { none, timeout, auth, permission, noServers, other }

class VpnController extends ChangeNotifier {
  static const String _kSelectedPathKey = 'onevpn_selected_server_path';
  static const String _kUsernameKey = 'onevpn_custom_username';
  static const String _kPasswordKey = 'onevpn_custom_password';
  static const Duration _kConnectTimeout = Duration(seconds: 25);
  static const Duration _kAutoSyncThrottle = Duration(seconds: 30);
  static const String _kIpEndpoint = 'https://api.ipify.org?format=json';

  static const FlutterSecureStorage _secureStorage = FlutterSecureStorage(
    aOptions: AndroidOptions(
      encryptedSharedPreferences: true,
      resetOnError: true,
    ),
  );

  final GitHubServerService serverService = GitHubServerService();
  final AppSettings settings = AppSettings();
  final GeoService geo = GeoService();
  final http.Client _ipClient = http.Client();
  late final OpenVPN _openVpn;

  VPNStage _stage = VPNStage.disconnected;
  VpnStatus? _status;
  List<VpnServer> _servers = const [];
  VpnServer? _selectedServer;
  bool _initialized = false;
  bool _initializing = false;
  bool _disposed = false;
  bool _isSyncing = false;
  bool _isPinging = false;
  bool _isConnectInProgress = false;
  DateTime? _lastSyncedAt;
  String? _statusMessage;
  String? _lastError;
  ErrorKind _errorKind = ErrorKind.none;
  String _repoLabel =
      '${GitHubServerService.defaultOwner}/${GitHubServerService.defaultRepo} (${GitHubServerService.defaultBranch})';
  final List<String> _logs = [];
  StreamSubscription? _logSub;
  Timer? _connectTimeoutTimer;
  Timer? _ipTimer;

  // Public IP lookup.
  String? _publicIp;
  bool _publicIpViaTunnel = false;
  bool _ipLoading = false;
  String? _ipError;
  DateTime? _ipAt;

  // Session byte baseline, used to turn the engine's per-session counters into
  // lifetime usage deltas.
  int _lastIn = 0;
  int _lastOut = 0;
  bool _usageBaselineSet = false;

  // Auto-reconnect. A drop the user did not ask for is retried a few times.
  static const int _kMaxAutoRetries = 3;
  static const Duration _kStableSession = Duration(minutes: 2);
  bool _userStopped = false;
  int _autoRetries = 0;
  DateTime? _connectedAt;
  Timer? _retryTimer;

  /// Auto-reconnect only runs while the app is on screen, so tapping
  /// Disconnect in the system notification is never overridden.
  bool appInForeground = true;

  // Rolling throughput samples (bytes/s) for the activity chart.
  static const int _kHistoryLen = 60;
  final List<int> _speedInHistory = [];
  final List<int> _speedOutHistory = [];

  // Diagnostics.
  bool _diagRunning = false;
  int? _diagPingMs;
  String? _diagEndpoint;
  DateTime? _diagAt;

  String get repoLabel => _repoLabel;
  VPNStage get stage => _stage;
  VpnStatus? get status => _status;
  List<VpnServer> get servers => _servers;
  VpnServer? get selectedServer => _selectedServer;
  bool get isSyncing => _isSyncing;
  bool get isPinging => _isPinging;
  bool get isInitialized => _initialized;
  DateTime? get lastSyncedAt => _lastSyncedAt;
  String? get statusMessage => _statusMessage;
  String? get lastError => _lastError;
  ErrorKind get errorKind => _errorKind;
  List<String> get logs => List.unmodifiable(_logs);

  String? get publicIp => _publicIp;
  bool get publicIpViaTunnel => _publicIpViaTunnel;
  bool get ipLoading => _ipLoading;
  String? get ipError => _ipError;
  DateTime? get ipCheckedAt => _ipAt;

  List<int> get speedInHistory => List.unmodifiable(_speedInHistory);
  List<int> get speedOutHistory => List.unmodifiable(_speedOutHistory);

  bool get diagRunning => _diagRunning;
  int? get diagPingMs => _diagPingMs;
  String? get diagEndpoint => _diagEndpoint;
  DateTime? get diagAt => _diagAt;

  bool get isConnected => _stage.isConnected;
  bool get isConnecting => _stage.isConnecting;
  bool get isDisconnected => _stage.isDisconnected;

  bool get hasFailed =>
      _lastError != null &&
      !isConnected &&
      !isConnecting &&
      _stage != VPNStage.disconnecting &&
      _stage != VPNStage.exiting;

  List<VpnServer> get favoriteServers => _servers
      .where((s) => settings.isFavorite(s.path))
      .toList(growable: false);

  List<VpnServer> get recentServers {
    final out = <VpnServer>[];
    for (final path in settings.recents) {
      final match = _servers.where((s) => s.path == path);
      if (match.isNotEmpty) out.add(match.first);
    }
    return out;
  }

  /// City of a server's IP, or null until the lookup finishes.
  String? cityOf(VpnServer s) => geo.cityFor(s.host);

  void resolveCities(Iterable<VpnServer> servers) =>
      geo.request(servers.map((s) => s.host));

  void _safeNotify() {
    if (!_disposed) {
      notifyListeners();
    }
  }

  void _fail(String message, [ErrorKind kind = ErrorKind.other]) {
    _lastError = message;
    _errorKind = kind;
    _safeNotify();
  }

  void dismissError() {
    _lastError = null;
    _errorKind = ErrorKind.none;
    _safeNotify();
  }

  Future<void> init() async {
    if (_initialized || _initializing) return;
    _initializing = true;

    await settings.load();
    settings.addListener(_safeNotify);
    await geo.load();
    geo.addListener(_safeNotify);

    await _migratePlaintextCredentials();

    _openVpn = OpenVPN(
      onVpnStageChanged: (stage, raw) {
        final prev = _stage;
        _stage = stage;
        if (stage.isConnected ||
            stage.isDisconnected ||
            stage == VPNStage.error ||
            stage == VPNStage.auth_failed ||
            stage == VPNStage.denied) {
          _cancelConnectTimeout();
        }
        if (stage == VPNStage.auth_failed) {
          _errorKind = ErrorKind.auth;
          _fetchLastError();
        } else if (stage == VPNStage.denied) {
          _errorKind = ErrorKind.permission;
          _lastError ??= 'VPN permission was declined.';
        } else if (stage == VPNStage.error) {
          _errorKind = ErrorKind.other;
          _fetchLastError();
        }
        if (stage.isConnected && prev != VPNStage.connected) {
          _onConnected();
        } else if (!stage.isConnected && prev == VPNStage.connected) {
          _onLeftConnected();
        }
        _safeNotify();
      },
      onVpnStatusChanged: (status) {
        _status = status;
        if (status != null) {
          _accumulateUsage(status);
          _recordSpeed(status);
        }
        _safeNotify();
      },
    );

    await _openVpn.initialize(
      lastStage: (stage) {
        _stage = stage;
        _safeNotify();
      },
      lastStatus: (status) {
        _status = status;
        _safeNotify();
      },
      disconnectOnTaskRemoved: false,
    );

    _initialized = true;
    _initializing = false;

    _logSub = _openVpn.logStream.listen((entry) {
      _logs.add('[${entry.level.name.toUpperCase()}] ${entry.message}');
      if (_logs.length > 200) {
        _logs.removeAt(0);
      }
      _safeNotify();
    });

    await syncServers();

    if (_stage.isDisconnected) {
      _scheduleIpRefresh(const Duration(milliseconds: 300));
    }

    if (settings.autoConnect &&
        settings.onboardingDone &&
        _stage.isDisconnected &&
        _selectedServer != null) {
      unawaited(connect());
    }
  }

  // ---- stage hooks ---------------------------------------------------------

  void _log(String line) {
    _logs.add('[APP] $line');
    if (_logs.length > 200) _logs.removeAt(0);
  }

  void _onConnected() {
    _connectedAt = DateTime.now();
    _retryTimer?.cancel();
    _speedInHistory.clear();
    _speedOutHistory.clear();
    _lastError = null;
    _errorKind = ErrorKind.none;
    _usageBaselineSet = false;
    final s = _selectedServer;
    if (s != null) {
      unawaited(settings.pushRecent(s.path));
    }
    _publicIp = null;
    _scheduleIpRefresh(const Duration(milliseconds: 1500));
  }

  void _onLeftConnected() {
    final lasted = _connectedAt == null
        ? Duration.zero
        : DateTime.now().difference(_connectedAt!);
    _connectedAt = null;
    _log('Tunnel closed after ${lasted.inSeconds}s '
        '(${_userStopped ? 'stopped from the app' : 'not requested by the app'})');
    if (lasted >= _kStableSession) _autoRetries = 0;
    _maybeAutoReconnect();
    _usageBaselineSet = false;
    unawaited(settings.flushUsage());
    _publicIp = null;
    _scheduleIpRefresh(const Duration(milliseconds: 1200));
  }

  void _scheduleIpRefresh(Duration delay) {
    _ipTimer?.cancel();
    if (!settings.showPublicIp) return;
    _ipTimer = Timer(delay, () {
      if (_disposed) return;
      refreshPublicIp();
    });
  }

  void _accumulateUsage(VpnStatus s) {
    if (!_stage.isConnected) return;
    final inB = int.tryParse(s.byteIn ?? '') ?? 0;
    final outB = int.tryParse(s.byteOut ?? '') ?? 0;
    if (!_usageBaselineSet) {
      // First sample of a session: remember it, count from the next one.
      _lastIn = inB;
      _lastOut = outB;
      _usageBaselineSet = true;
      return;
    }
    final dIn = inB >= _lastIn ? inB - _lastIn : inB;
    final dOut = outB >= _lastOut ? outB - _lastOut : outB;
    _lastIn = inB;
    _lastOut = outB;
    settings.addUsage(dIn, dOut);
  }

  void _recordSpeed(VpnStatus s) {
    if (!_stage.isConnected) return;
    _speedInHistory.add(s.speedIn ?? 0);
    _speedOutHistory.add(s.speedOut ?? 0);
    while (_speedInHistory.length > _kHistoryLen) {
      _speedInHistory.removeAt(0);
    }
    while (_speedOutHistory.length > _kHistoryLen) {
      _speedOutHistory.removeAt(0);
    }
  }

  void clearLogs() {
    _logs.clear();
    _safeNotify();
  }

  /// Call when the app goes to the background so usage is not lost.
  Future<void> flushUsage() => settings.flushUsage();

  Future<void> _migratePlaintextCredentials() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final legacyUser = prefs.getString(_kUsernameKey);
      final legacyPass = prefs.getString(_kPasswordKey);
      if ((legacyUser != null && legacyUser.isNotEmpty) ||
          (legacyPass != null && legacyPass.isNotEmpty)) {
        await _secureStorage.write(key: _kUsernameKey, value: legacyUser ?? '');
        await _secureStorage.write(key: _kPasswordKey, value: legacyPass ?? '');
        await prefs.remove(_kUsernameKey);
        await prefs.remove(_kPasswordKey);
      }
    } catch (_) {
      // Non-fatal: avoid blocking startup if Keystore is temporarily locked.
    }
  }

  void _startConnectTimeout() {
    _cancelConnectTimeout();
    _connectTimeoutTimer = Timer(_kConnectTimeout, () async {
      if (_disposed) return;
      if (isConnecting && !isConnected) {
        _userStopped = true;
        _log('Connect timeout (${_kConnectTimeout.inSeconds}s), stopping');
        _fail('Connection timed out. Please try another server.',
            ErrorKind.timeout);
        try {
          await _openVpn.disconnect();
        } catch (_) {}
        _safeNotify();
      }
    });
  }

  void _cancelConnectTimeout() {
    _connectTimeoutTimer?.cancel();
    _connectTimeoutTimer = null;
  }

  Future<void> _fetchLastError() async {
    try {
      final err = await _openVpn.lastError();
      if (err != null && err.trim().isNotEmpty) {
        _lastError = err.trim();
        _safeNotify();
      } else if (_lastError == null) {
        _lastError = _stage == VPNStage.auth_failed
            ? 'Authentication failed.'
            : 'Connection failed.';
        _safeNotify();
      }
    } catch (_) {}
  }

  // ---- servers -------------------------------------------------------------

  Future<void> syncServers({bool force = false}) async {
    if (_isSyncing) return;
    if (!force &&
        _lastSyncedAt != null &&
        DateTime.now().difference(_lastSyncedAt!) < _kAutoSyncThrottle) {
      return;
    }

    _isSyncing = true;
    _statusMessage = null;
    _safeNotify();

    try {
      final result = await serverService.syncServers(force: force);
      final cfg = await serverService.getRepoConfig();
      _repoLabel = '${cfg.owner}/${cfg.repo} (${cfg.branch})';
      _servers = result.servers;
      _lastSyncedAt = result.syncedAt;
      _statusMessage = result.warning;

      final prefs = await SharedPreferences.getInstance();
      final savedPath = _selectedServer?.path ?? prefs.getString(_kSelectedPathKey);

      if (_servers.isEmpty) {
        _selectedServer = null;
      } else if (savedPath != null) {
        final match = _servers.where((s) => s.path == savedPath);
        if (match.isNotEmpty) {
          _selectedServer = match.first;
        } else {
          // Previously selected server was deleted from GitHub -> auto switch
          _selectedServer = _servers.first;
          await prefs.setString(_kSelectedPathKey, _selectedServer!.path);
        }
      } else {
        _selectedServer = _servers.first;
        await prefs.setString(_kSelectedPathKey, _selectedServer!.path);
      }

      await settings.pruneTo(_servers.map((s) => s.path).toSet());
    } finally {
      _isSyncing = false;
      _safeNotify();
    }
  }

  Future<void> selectServer(VpnServer server, {bool reconnectIfConnected = false}) async {
    _selectedServer = server;
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kSelectedPathKey, server.path);
    _safeNotify();

    if (reconnectIfConnected && (isConnected || isConnecting)) {
      await connect();
    }
  }

  Future<void> toggleFavorite(VpnServer server) =>
      settings.toggleFavorite(server.path);

  // ---- connection ----------------------------------------------------------

  Future<void> toggleConnection() async {
    if (isConnected || isConnecting) {
      await disconnect();
    } else {
      await connect();
    }
  }

  /// Retries a tunnel that dropped without the user asking for it.
  void _maybeAutoReconnect() {
    if (_userStopped || !settings.autoReconnect || _disposed) return;
    if (!appInForeground || _selectedServer == null) return;
    final ended = _stage == VPNStage.disconnecting ||
        _stage == VPNStage.exiting ||
        _stage.isDisconnected;
    if (!ended) return; // the engine is retrying by itself
    // Android revoked permission or login failed: retrying cannot help.
    if (_errorKind == ErrorKind.permission || _errorKind == ErrorKind.auth) return;

    if (_autoRetries >= _kMaxAutoRetries) {
      _log('Auto-reconnect gave up after $_autoRetries attempts');
      _fail('The connection keeps dropping. Try another server.');
      return;
    }
    _autoRetries++;
    final attempt = _autoRetries;
    final delay = Duration(seconds: 2 * attempt);
    _log('Auto-reconnect $attempt/$_kMaxAutoRetries in ${delay.inSeconds}s');
    _retryTimer?.cancel();
    _retryTimer = Timer(delay, () {
      if (_disposed || _userStopped) return;
      if (!_stage.isDisconnected && _stage != VPNStage.exiting) return;
      connect(isAutoRetry: true);
    });
  }

  Future<void> connect({bool isAutoRetry = false}) async {
    if (_isConnectInProgress) return;
    if (!_initialized) {
      await init();
    }

    _isConnectInProgress = true;
    try {
      if (_selectedServer == null) {
        await syncServers(force: true);
        if (_selectedServer == null) {
          _fail('No .ovpn server found in GitHub repository.',
              ErrorKind.noServers);
          return;
        }
      }

      if (isConnected || isConnecting) {
        await disconnect();
        await Future<void>.delayed(const Duration(milliseconds: 350));
      }

      _userStopped = false;
      if (!isAutoRetry) _autoRetries = 0;
      _retryTimer?.cancel();
      _lastError = null;
      _errorKind = ErrorKind.none;
      _safeNotify();

      // Request Android 13+ notification permission gracefully
      try {
        final status = await Permission.notification.status;
        if (!status.isGranted) {
          await Permission.notification.request();
        }
      } catch (_) {}

      final target = _selectedServer!;
      final fetched = await serverService.fetchOvpnConfig(target);
      final detectedProto =
          GitHubServerService.extractProtocolFromConfig(fetched, target.protocol);
      if (detectedProto != target.protocol) {
        final updatedTarget = target.copyWith(protocol: detectedProto);
        _selectedServer = updatedTarget;
        _servers = _servers
            .map((s) => s.path == updatedTarget.path ? updatedTarget : s)
            .toList();
        _safeNotify();
      }

      // User-selected resolvers are appended to the profile at connect time.
      final config = OvpnTuning.applyDns(fetched, settings.effectiveDnsServers);

      final creds = await getSavedCredentials();
      String username = '';
      String password = '';

      if (GitHubServerService.requiresAuthUserPass(config)) {
        final isPublicFreeServer =
            target.source.toLowerCase().contains('vpngate') ||
                target.path.toLowerCase().contains('vpngate');
        if (!isPublicFreeServer &&
            (creds.username.isNotEmpty || creds.password.isNotEmpty)) {
          username = creds.username;
          password = creds.password;
        } else {
          // Default credentials fallback for public VPNGate/free servers
          username = 'vpn';
          password = 'vpn';
        }
      }

      _startConnectTimeout();
      final started = await _openVpn.connect(
        config,
        'OneVPN • ${target.name}',
        username: username,
        password: password,
        certIsRequired: null,
      );

      if (!started) {
        _cancelConnectTimeout();
        _fail('VPN permission was declined.', ErrorKind.permission);
      }
    } on PlatformException catch (e) {
      _cancelConnectTimeout();
      _fail(e.message ?? e.code);
    } catch (e) {
      _cancelConnectTimeout();
      _fail(e.toString().replaceFirst('Exception: ', ''));
    } finally {
      _isConnectInProgress = false;
    }
  }

  Future<void> disconnect() async {
    _userStopped = true;
    _retryTimer?.cancel();
    _log('Disconnect requested from the app');
    _cancelConnectTimeout();
    try {
      await _openVpn.disconnect();
    } catch (e) {
      _fail(e.toString());
    }
  }

  /// Asks Android for the VPN permission up front (used by onboarding).
  Future<bool> requestVpnPermission() async {
    try {
      if (!_initialized) await init();
      return await _openVpn.requestPermissionAndroid();
    } catch (_) {
      return false;
    }
  }

  // ---- latency / fastest ---------------------------------------------------

  Future<void> pingAllServers() async {
    if (_isPinging || _servers.isEmpty) return;
    _isPinging = true;
    _safeNotify();

    try {
      final updated = List<VpnServer>.from(_servers);
      // Ping in small parallel batches of 4
      for (int i = 0; i < updated.length; i += 4) {
        if (_disposed) return;
        final end = (i + 4 > updated.length) ? updated.length : i + 4;
        final batch = updated.sublist(i, end);
        final results = await Future.wait(
          batch.map((s) => serverService.measureServerPing(s)),
        );
        for (int j = 0; j < results.length; j++) {
          final latency = results[j];
          updated[i + j] = updated[i + j].copyWith(
            pingMs: latency,
            clearPing: latency == null,
          );
        }
        _servers = List<VpnServer>.from(updated);
        if (_selectedServer != null) {
          final match = _servers.where((s) => s.path == _selectedServer!.path);
          if (match.isNotEmpty) _selectedServer = match.first;
        }
        _safeNotify();
      }
    } finally {
      _isPinging = false;
      _safeNotify();
    }
  }

  /// Servers matching the preferred protocol; falls back to all servers when
  /// none match so "Fastest" never has an empty pool.
  List<VpnServer> _fastestPool() {
    final pref = settings.preferredProtocol;
    if (pref == 'AUTO') return _servers;
    final matching = _servers.where((s) => s.protocol == pref).toList();
    return matching.isNotEmpty ? matching : _servers;
  }

  Future<void> connectSmartFastest() async {
    if (_servers.isEmpty) {
      await syncServers(force: true);
    }
    if (_servers.isEmpty) return;

    await pingAllServers();
    final pool = _fastestPool();
    final reachable = pool.where((s) => s.pingMs != null && s.pingMs! >= 0).toList()
      ..sort((a, b) => a.pingMs!.compareTo(b.pingMs!));

    final best = reachable.isNotEmpty ? reachable.first : pool.first;
    await selectServer(best);
    await connect();
  }

  // ---- public IP -----------------------------------------------------------

  Future<void> refreshPublicIp({bool force = false}) async {
    if (!force && !settings.showPublicIp) return;
    if (_ipLoading) return;
    _ipLoading = true;
    _ipError = null;
    _safeNotify();

    final viaTunnel = _stage.isConnected;
    try {
      final res = await _ipClient
          .get(Uri.parse(_kIpEndpoint))
          .timeout(const Duration(seconds: 8));
      if (res.statusCode == 200) {
        final decoded = jsonDecode(res.body);
        final ip = decoded is Map ? decoded['ip'] : null;
        if (ip is String && InternetAddress.tryParse(ip) != null) {
          // Ignore a result that raced with a connection state change.
          if (viaTunnel == _stage.isConnected) {
            _publicIp = ip;
            _publicIpViaTunnel = viaTunnel;
            _ipAt = DateTime.now();
          }
        } else {
          _ipError = 'Unexpected response';
        }
      } else {
        _ipError = 'Lookup failed (HTTP ${res.statusCode})';
      }
    } catch (_) {
      _ipError = 'Could not reach lookup service';
    } finally {
      _ipLoading = false;
      _safeNotify();
    }
  }

  // ---- diagnostics ---------------------------------------------------------

  Future<void> runDiagnostics() async {
    if (_diagRunning) return;
    _diagRunning = true;
    _safeNotify();
    try {
      final target = _selectedServer;
      if (target != null) {
        try {
          final cfg = await serverService.fetchOvpnConfig(target);
          final ep = GitHubServerService.extractRemoteEndpoint(cfg);
          _diagEndpoint = ep == null ? null : '${ep.host}:${ep.port}';
        } catch (_) {
          _diagEndpoint = null;
        }
        _diagPingMs = await serverService.measureServerPing(target);
      }
      await refreshPublicIp(force: true);
      _diagAt = DateTime.now();
    } finally {
      _diagRunning = false;
      _safeNotify();
    }
  }

  /// Plain-text report for support. Contains the server address and recent
  /// engine log lines, never credentials.
  String buildDiagnosticsReport() {
    final b = StringBuffer();
    final s = _selectedServer;
    b.writeln('OneVPN diagnostics');
    b.writeln('Time: ${DateTime.now().toIso8601String()}');
    b.writeln('Stage: ${_stage.name}');
    b.writeln('Server: ${s == null ? '-' : '${s.country} / ${s.name} / ${s.protocol}'}');
    b.writeln('Endpoint: ${_diagEndpoint ?? '-'}');
    b.writeln('Reachability: ${_diagPingMs == null ? '-' : '$_diagPingMs ms'}');
    b.writeln('Public IP: ${_publicIp ?? '-'}${_publicIpViaTunnel ? ' (via tunnel)' : ''}');
    final dns = settings.effectiveDnsServers;
    b.writeln('Extra DNS: ${dns.isEmpty ? 'none' : dns.join(', ')}');
    b.writeln('Preferred protocol: ${settings.preferredProtocol}');
    b.writeln('Last error: ${_lastError ?? '-'}');
    b.writeln('Repo: $_repoLabel');
    b.writeln('--- last log lines ---');
    final tail = _logs.length > 15 ? _logs.sublist(_logs.length - 15) : _logs;
    for (final l in tail) {
      b.writeln(l);
    }
    return b.toString();
  }

  Future<void> openSystemVpnSettings() async {
    try {
      await _openVpn.openVpnSettings();
    } catch (_) {}
  }

  Future<({String username, String password})> getSavedCredentials() async {
    try {
      final user = await _secureStorage.read(key: _kUsernameKey);
      final pass = await _secureStorage.read(key: _kPasswordKey);
      return (
        username: (user ?? '').trim(),
        password: (pass ?? '').trim(),
      );
    } catch (_) {
      return (username: '', password: '');
    }
  }

  Future<void> saveCredentials(String username, String password) async {
    await _secureStorage.write(key: _kUsernameKey, value: username.trim());
    await _secureStorage.write(key: _kPasswordKey, value: password.trim());
  }

  // ---- presentation helpers ------------------------------------------------

  /// One-word status shown under the dial.
  String get statusWord {
    switch (_stage) {
      case VPNStage.connected:
        return 'PROTECTED';
      case VPNStage.reconnect:
        return 'RECONNECTING';
      case VPNStage.no_network:
        return 'NO NETWORK';
      case VPNStage.disconnecting:
      case VPNStage.exiting:
        return 'DISCONNECTING';
      case VPNStage.denied:
      case VPNStage.auth_failed:
      case VPNStage.error:
        return 'FAILED';
      default:
        if (isConnecting) return 'CONNECTING';
        return hasFailed ? 'FAILED' : 'DISCONNECTED';
    }
  }

  /// Sub-line shown under the status word: what the engine is doing now.
  String get stageDetail {
    switch (_stage) {
      case VPNStage.connected:
        return 'Traffic is going through the tunnel';
      case VPNStage.prepare:
        return 'Waiting for VPN permission';
      case VPNStage.vpn_generate_config:
      case VPNStage.get_config:
        return 'Preparing profile';
      case VPNStage.resolve:
        return 'Resolving server address';
      case VPNStage.tcp_connect:
      case VPNStage.udp_connect:
      case VPNStage.connecting:
      case VPNStage.wait_connection:
        return 'Opening connection to server';
      case VPNStage.authenticating:
      case VPNStage.authentication:
      case VPNStage.auth_pending:
        return 'Authenticating';
      case VPNStage.assign_ip:
        return 'Assigning tunnel address';
      case VPNStage.add_routes:
        return 'Adding routes';
      case VPNStage.reconnect:
        return 'Connection dropped, retrying';
      case VPNStage.no_network:
        return 'Waiting for a network connection';
      case VPNStage.paused:
        return 'Paused';
      case VPNStage.disconnecting:
      case VPNStage.exiting:
        return 'Closing tunnel';
      case VPNStage.denied:
        return 'VPN permission denied';
      case VPNStage.auth_failed:
        return 'Server rejected the credentials';
      case VPNStage.error:
        return 'Could not establish the tunnel';
      default:
        return 'Your traffic is not going through a VPN';
    }
  }

  @override
  void dispose() {
    _disposed = true;
    _cancelConnectTimeout();
    _retryTimer?.cancel();
    _ipTimer?.cancel();
    _logSub?.cancel();
    settings.removeListener(_safeNotify);
    geo.removeListener(_safeNotify);
    geo.dispose();
    unawaited(settings.flushUsage());
    _ipClient.close();
    if (_initialized) {
      _openVpn.dispose();
    }
    serverService.dispose();
    settings.dispose();
    super.dispose();
  }
}
