import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:openvpn_flutter/openvpn_flutter.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/vpn_server.dart';
import 'github_server_service.dart';

class VpnController extends ChangeNotifier {
  static const String _kSelectedPathKey = 'onevpn_selected_server_path';
  static const String _kUsernameKey = 'onevpn_custom_username';
  static const String _kPasswordKey = 'onevpn_custom_password';
  static const Duration _kConnectTimeout = Duration(seconds: 25);
  static const Duration _kAutoSyncThrottle = Duration(seconds: 30);

  static const FlutterSecureStorage _secureStorage = FlutterSecureStorage(
    aOptions: AndroidOptions(
      encryptedSharedPreferences: true,
      resetOnError: true,
    ),
  );

  final GitHubServerService serverService = GitHubServerService();
  late final OpenVPN _openVpn;

  VPNStage _stage = VPNStage.disconnected;
  VpnStatus? _status;
  List<VpnServer> _servers = const [];
  VpnServer? _selectedServer;
  bool _initialized = false;
  bool _disposed = false;
  bool _isSyncing = false;
  bool _isPinging = false;
  bool _isConnectInProgress = false;
  DateTime? _lastSyncedAt;
  String? _statusMessage;
  String? _lastError;
  String _repoLabel =
      '${GitHubServerService.defaultOwner}/${GitHubServerService.defaultRepo} (${GitHubServerService.defaultBranch})';
  final List<String> _logs = [];
  StreamSubscription? _logSub;
  Timer? _connectTimeoutTimer;

  String get repoLabel => _repoLabel;
  VPNStage get stage => _stage;
  VpnStatus? get status => _status;
  List<VpnServer> get servers => _servers;
  VpnServer? get selectedServer => _selectedServer;
  bool get isSyncing => _isSyncing;
  bool get isPinging => _isPinging;
  DateTime? get lastSyncedAt => _lastSyncedAt;
  String? get statusMessage => _statusMessage;
  String? get lastError => _lastError;
  List<String> get logs => List.unmodifiable(_logs);

  bool get isConnected => _stage.isConnected;
  bool get isConnecting => _stage.isConnecting;
  bool get isDisconnected => _stage.isDisconnected;

  void _safeNotify() {
    if (!_disposed) {
      notifyListeners();
    }
  }

  Future<void> init() async {
    if (_initialized) return;

    await _migratePlaintextCredentials();

    _openVpn = OpenVPN(
      onVpnStageChanged: (stage, raw) {
        _stage = stage;
        if (stage.isConnected ||
            stage.isDisconnected ||
            stage == VPNStage.error ||
            stage == VPNStage.auth_failed ||
            stage == VPNStage.denied) {
          _cancelConnectTimeout();
        }
        if (stage == VPNStage.error || stage == VPNStage.auth_failed) {
          _fetchLastError();
        }
        _safeNotify();
      },
      onVpnStatusChanged: (status) {
        _status = status;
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

    _logSub = _openVpn.logStream.listen((entry) {
      _logs.add('[${entry.level.name.toUpperCase()}] ${entry.message}');
      if (_logs.length > 200) {
        _logs.removeAt(0);
      }
      _safeNotify();
    });

    await syncServers();
  }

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
        _lastError = 'Connection timed out. Please try another server.';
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
      }
    } catch (_) {}
  }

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

  Future<void> toggleConnection() async {
    if (isConnected || isConnecting) {
      await disconnect();
    } else {
      await connect();
    }
  }

  Future<void> connect() async {
    if (_isConnectInProgress) return;
    if (!_initialized) {
      await init();
    }

    _isConnectInProgress = true;
    try {
      if (_selectedServer == null) {
        await syncServers(force: true);
        if (_selectedServer == null) {
          _lastError = 'No .ovpn server found in GitHub repository.';
          _safeNotify();
          return;
        }
      }

      if (isConnected || isConnecting) {
        await disconnect();
        await Future<void>.delayed(const Duration(milliseconds: 350));
      }

      _lastError = null;
      _safeNotify();

      // Request Android 13+ notification permission gracefully
      try {
        final status = await Permission.notification.status;
        if (!status.isGranted) {
          await Permission.notification.request();
        }
      } catch (_) {}

      final target = _selectedServer!;
      final config = await serverService.fetchOvpnConfig(target);
      final detectedProto =
          GitHubServerService.extractProtocolFromConfig(config, target.protocol);
      if (detectedProto != target.protocol) {
        final updatedTarget = target.copyWith(protocol: detectedProto);
        _selectedServer = updatedTarget;
        _servers = _servers
            .map((s) => s.path == updatedTarget.path ? updatedTarget : s)
            .toList();
        _safeNotify();
      }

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
        _lastError = 'VPN permission was declined.';
        _safeNotify();
      }
    } on PlatformException catch (e) {
      _cancelConnectTimeout();
      _lastError = e.message ?? e.code;
      _safeNotify();
    } catch (e) {
      _cancelConnectTimeout();
      _lastError = e.toString().replaceFirst('Exception: ', '');
      _safeNotify();
    } finally {
      _isConnectInProgress = false;
    }
  }

  Future<void> disconnect() async {
    _cancelConnectTimeout();
    try {
      await _openVpn.disconnect();
    } catch (e) {
      _lastError = e.toString();
      _safeNotify();
    }
  }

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

  Future<void> connectSmartFastest() async {
    if (_servers.isEmpty) {
      await syncServers(force: true);
    }
    if (_servers.isEmpty) return;

    await pingAllServers();
    final reachable = _servers.where((s) => s.pingMs != null && s.pingMs! >= 0).toList()
      ..sort((a, b) => a.pingMs!.compareTo(b.pingMs!));

    final best = reachable.isNotEmpty ? reachable.first : _servers.first;
    await selectServer(best);
    await connect();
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

  String get stageLabel {
    switch (_stage) {
      case VPNStage.connected:
        return 'Protected & Connected';
      case VPNStage.connecting:
      case VPNStage.prepare:
      case VPNStage.vpn_generate_config:
      case VPNStage.resolve:
      case VPNStage.tcp_connect:
      case VPNStage.wait_connection:
      case VPNStage.authenticating:
      case VPNStage.get_config:
      case VPNStage.assign_ip:
      case VPNStage.add_routes:
        return 'Establishing Secure Tunnel...';
      case VPNStage.reconnect:
        return 'Reconnecting...';
      case VPNStage.disconnecting:
      case VPNStage.exiting:
        return 'Disconnecting...';
      case VPNStage.denied:
        return 'Permission Denied';
      case VPNStage.auth_failed:
        return 'Authentication Failed';
      case VPNStage.no_network:
        return 'Waiting for Network';
      case VPNStage.error:
        return 'Connection Failed';
      default:
        return 'Tap to Protect Your Connection';
    }
  }

  @override
  void dispose() {
    _disposed = true;
    _cancelConnectTimeout();
    _logSub?.cancel();
    if (_initialized) {
      _openVpn.dispose();
    }
    serverService.dispose();
    super.dispose();
  }
}
