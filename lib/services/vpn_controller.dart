import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:openvpn_flutter/openvpn_flutter.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/vpn_server.dart';
import 'github_server_service.dart';

class VpnController extends ChangeNotifier {
  static const String _kSelectedPathKey = 'onevpn_selected_server_path';
  static const String _kUsernameKey = 'onevpn_custom_username';
  static const String _kPasswordKey = 'onevpn_custom_password';

  final GitHubServerService serverService = GitHubServerService();
  late final OpenVPN _openVpn;

  VPNStage _stage = VPNStage.disconnected;
  VpnStatus? _status;
  List<VpnServer> _servers = const [];
  VpnServer? _selectedServer;
  bool _isSyncing = false;
  bool _isPinging = false;
  DateTime? _lastSyncedAt;
  String? _statusMessage;
  String? _lastError;
  final List<String> _logs = [];
  StreamSubscription? _logSub;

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

  Future<void> init() async {
    _openVpn = OpenVPN(
      onVpnStageChanged: (stage, raw) {
        _stage = stage;
        if (stage == VPNStage.error || stage == VPNStage.auth_failed) {
          _fetchLastError();
        }
        notifyListeners();
      },
      onVpnStatusChanged: (status) {
        _status = status;
        notifyListeners();
      },
    );

    _openVpn.initialize(
      lastStage: (stage) {
        _stage = stage;
        notifyListeners();
      },
      lastStatus: (status) {
        _status = status;
        notifyListeners();
      },
      disconnectOnTaskRemoved: false,
    );

    _logSub = _openVpn.logStream.listen((entry) {
      _logs.add('[${entry.level.name.toUpperCase()}] ${entry.message}');
      if (_logs.length > 200) {
        _logs.removeAt(0);
      }
      notifyListeners();
    });

    await syncServers();
  }

  Future<void> _fetchLastError() async {
    try {
      final err = await _openVpn.lastError();
      if (err != null && err.trim().isNotEmpty) {
        _lastError = err.trim();
        notifyListeners();
      }
    } catch (_) {}
  }

  Future<void> syncServers({bool force = false}) async {
    if (_isSyncing) return;
    _isSyncing = true;
    _statusMessage = null;
    notifyListeners();

    final result = await serverService.syncServers(force: force);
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

    _isSyncing = false;
    notifyListeners();
  }

  Future<void> selectServer(VpnServer server, {bool reconnectIfConnected = false}) async {
    _selectedServer = server;
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kSelectedPathKey, server.path);
    notifyListeners();

    if (reconnectIfConnected && isConnected) {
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
    if (_selectedServer == null) {
      await syncServers(force: true);
      if (_selectedServer == null) {
        _lastError = 'No .ovpn server found in GitHub repository.';
        notifyListeners();
        return;
      }
    }

    _lastError = null;
    notifyListeners();

    // Request Android 13+ notification permission gracefully
    try {
      final status = await Permission.notification.status;
      if (!status.isGranted) {
        await Permission.notification.request();
      }
    } catch (_) {}

    final target = _selectedServer!;
    try {
      final config = await serverService.fetchOvpnConfig(target);
      final prefs = await SharedPreferences.getInstance();
      final customUser = prefs.getString(_kUsernameKey)?.trim() ?? '';
      final customPass = prefs.getString(_kPasswordKey)?.trim() ?? '';

      String username = customUser;
      String password = customPass;

      // Default credentials fallback for public VPNGate/free servers if auth-user-pass is required
      if (GitHubServerService.requiresAuthUserPass(config) &&
          username.isEmpty &&
          password.isEmpty) {
        username = 'vpn';
        password = 'vpn';
      }

      final started = await _openVpn.connect(
        config,
        'OneVPN • ${target.name}',
        username: username,
        password: password,
        certIsRequired: null,
      );

      if (!started) {
        _lastError = 'VPN permission was declined.';
        notifyListeners();
      }
    } on PlatformException catch (e) {
      _lastError = e.message ?? e.code;
      notifyListeners();
    } catch (e) {
      _lastError = e.toString().replaceFirst('Exception: ', '');
      notifyListeners();
    }
  }

  Future<void> disconnect() async {
    try {
      await _openVpn.disconnect();
    } catch (e) {
      _lastError = e.toString();
      notifyListeners();
    }
  }

  Future<void> pingAllServers() async {
    if (_isPinging || _servers.isEmpty) return;
    _isPinging = true;
    notifyListeners();

    final updated = List<VpnServer>.from(_servers);
    // Ping in small parallel batches of 4
    for (int i = 0; i < updated.length; i += 4) {
      final end = (i + 4 > updated.length) ? updated.length : i + 4;
      final batch = updated.sublist(i, end);
      final results = await Future.wait(
        batch.map((s) => serverService.measureServerPing(s)),
      );
      for (int j = 0; j < results.length; j++) {
        updated[i + j] = updated[i + j].copyWith(pingMs: results[j]);
      }
      _servers = List<VpnServer>.from(updated);
      if (_selectedServer != null) {
        final match = _servers.where((s) => s.path == _selectedServer!.path);
        if (match.isNotEmpty) _selectedServer = match.first;
      }
      notifyListeners();
    }

    _isPinging = false;
    notifyListeners();
  }

  Future<void> connectSmartFastest() async {
    if (_servers.isEmpty) {
      await syncServers(force: true);
    }
    if (_servers.isEmpty) return;

    await pingAllServers();
    final reachable = _servers.where((s) => s.pingMs != null).toList()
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
    final prefs = await SharedPreferences.getInstance();
    return (
      username: prefs.getString(_kUsernameKey) ?? '',
      password: prefs.getString(_kPasswordKey) ?? '',
    );
  }

  Future<void> saveCredentials(String username, String password) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kUsernameKey, username.trim());
    await prefs.setString(_kPasswordKey, password.trim());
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
    _logSub?.cancel();
    _openVpn.dispose();
    super.dispose();
  }
}
