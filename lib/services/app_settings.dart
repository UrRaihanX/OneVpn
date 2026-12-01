import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'ovpn_tuning.dart';

/// User preferences and small bits of local history (favorites, recents,
/// lifetime data usage). Everything here is stored on the device only.
class AppSettings extends ChangeNotifier {
  static const _kTheme = 'ov_theme_mode';
  static const _kAutoConnect = 'ov_auto_connect';
  static const _kAutoReconnect = 'ov_auto_reconnect';
  static const _kShowIp = 'ov_show_public_ip';
  static const _kProtocol = 'ov_preferred_protocol';
  static const _kDnsPreset = 'ov_dns_preset';
  static const _kDnsCustom = 'ov_dns_custom';
  static const _kFavorites = 'ov_favorites';
  static const _kRecents = 'ov_recents';
  static const _kOnboarded = 'ov_onboarding_done';
  static const _kUsageIn = 'ov_usage_in';
  static const _kUsageOut = 'ov_usage_out';
  static const _kUsageSince = 'ov_usage_since';

  static const int maxRecents = 5;
  static const Duration _usageFlushEvery = Duration(seconds: 30);

  bool _loaded = false;
  bool get loaded => _loaded;

  ThemeMode themeMode = ThemeMode.dark;
  bool autoConnect = false;
  bool autoReconnect = true;
  bool showPublicIp = true;

  /// 'AUTO', 'UDP' or 'TCP'. Steers "Fastest" and the default server filter.
  String preferredProtocol = 'AUTO';

  /// 'off', 'cloudflare', 'google', 'quad9', 'adguard' or 'custom'.
  String dnsPreset = 'off';
  String customDns = '';

  bool onboardingDone = false;

  final Set<String> _favorites = {};
  final List<String> _recents = [];

  int usageIn = 0;
  int usageOut = 0;
  DateTime? usageSince;
  DateTime _lastUsageFlush = DateTime.fromMillisecondsSinceEpoch(0);
  bool _usageDirty = false;

  Set<String> get favorites => Set.unmodifiable(_favorites);
  List<String> get recents => List.unmodifiable(_recents);

  bool isFavorite(String path) => _favorites.contains(path);

  /// The resolvers that will be added to the profile, empty when DNS is "off"
  /// or the custom list is invalid.
  List<String> get effectiveDnsServers {
    if (dnsPreset == 'custom') return OvpnTuning.parseDnsList(customDns);
    return OvpnTuning.dnsPresets[dnsPreset] ?? const [];
  }

  Future<void> load() async {
    if (_loaded) return;
    final p = await SharedPreferences.getInstance();

    themeMode = switch (p.getString(_kTheme)) {
      'light' => ThemeMode.light,
      'system' => ThemeMode.system,
      _ => ThemeMode.dark,
    };
    autoConnect = p.getBool(_kAutoConnect) ?? false;
    autoReconnect = p.getBool(_kAutoReconnect) ?? true;
    showPublicIp = p.getBool(_kShowIp) ?? true;

    preferredProtocol = switch (p.getString(_kProtocol)) {
      'UDP' => 'UDP',
      'TCP' => 'TCP',
      _ => 'AUTO',
    };

    final dns = p.getString(_kDnsPreset) ?? 'off';
    dnsPreset = (dns == 'custom' || OvpnTuning.dnsPresets.containsKey(dns))
        ? dns
        : 'off';
    customDns = p.getString(_kDnsCustom) ?? '';

    onboardingDone = p.getBool(_kOnboarded) ?? false;

    _favorites
      ..clear()
      ..addAll(p.getStringList(_kFavorites) ?? const []);
    _recents
      ..clear()
      ..addAll(p.getStringList(_kRecents) ?? const []);

    usageIn = p.getInt(_kUsageIn) ?? 0;
    usageOut = p.getInt(_kUsageOut) ?? 0;
    usageSince = DateTime.tryParse(p.getString(_kUsageSince) ?? '');

    _loaded = true;
    notifyListeners();
  }

  Future<SharedPreferences> get _prefs => SharedPreferences.getInstance();

  Future<void> setThemeMode(ThemeMode m) async {
    themeMode = m;
    notifyListeners();
    final p = await _prefs;
    await p.setString(_kTheme, switch (m) {
      ThemeMode.light => 'light',
      ThemeMode.system => 'system',
      ThemeMode.dark => 'dark',
    });
  }

  Future<void> setAutoConnect(bool v) async {
    autoConnect = v;
    notifyListeners();
    await (await _prefs).setBool(_kAutoConnect, v);
  }

  Future<void> setAutoReconnect(bool v) async {
    autoReconnect = v;
    notifyListeners();
    await (await _prefs).setBool(_kAutoReconnect, v);
  }

  Future<void> setShowPublicIp(bool v) async {
    showPublicIp = v;
    notifyListeners();
    await (await _prefs).setBool(_kShowIp, v);
  }

  Future<void> setPreferredProtocol(String v) async {
    preferredProtocol = v;
    notifyListeners();
    await (await _prefs).setString(_kProtocol, v);
  }

  Future<void> setDnsPreset(String v) async {
    dnsPreset = v;
    notifyListeners();
    await (await _prefs).setString(_kDnsPreset, v);
  }

  Future<void> setCustomDns(String v) async {
    customDns = v.trim();
    notifyListeners();
    await (await _prefs).setString(_kDnsCustom, customDns);
  }

  Future<void> completeOnboarding() async {
    onboardingDone = true;
    notifyListeners();
    await (await _prefs).setBool(_kOnboarded, true);
  }

  Future<void> toggleFavorite(String path) async {
    if (!_favorites.add(path)) _favorites.remove(path);
    notifyListeners();
    await (await _prefs).setStringList(_kFavorites, _favorites.toList());
  }

  Future<void> pushRecent(String path) async {
    _recents.remove(path);
    _recents.insert(0, path);
    while (_recents.length > maxRecents) {
      _recents.removeLast();
    }
    notifyListeners();
    await (await _prefs).setStringList(_kRecents, _recents);
  }

  /// Drops favorites/recents that no longer exist in the synced server list.
  Future<void> pruneTo(Set<String> validPaths) async {
    if (validPaths.isEmpty) return;
    final favBefore = _favorites.length;
    final recBefore = _recents.length;
    _favorites.removeWhere((e) => !validPaths.contains(e));
    _recents.removeWhere((e) => !validPaths.contains(e));
    if (favBefore == _favorites.length && recBefore == _recents.length) return;
    notifyListeners();
    final p = await _prefs;
    await p.setStringList(_kFavorites, _favorites.toList());
    await p.setStringList(_kRecents, _recents);
  }

  // ---- lifetime data usage -------------------------------------------------

  void addUsage(int bytesIn, int bytesOut) {
    if (bytesIn <= 0 && bytesOut <= 0) return;
    usageSince ??= DateTime.now();
    usageIn += bytesIn;
    usageOut += bytesOut;
    _usageDirty = true;
    notifyListeners();
    if (DateTime.now().difference(_lastUsageFlush) >= _usageFlushEvery) {
      flushUsage();
    }
  }

  Future<void> flushUsage() async {
    if (!_usageDirty) return;
    _usageDirty = false;
    _lastUsageFlush = DateTime.now();
    final p = await _prefs;
    await p.setInt(_kUsageIn, usageIn);
    await p.setInt(_kUsageOut, usageOut);
    if (usageSince != null) {
      await p.setString(_kUsageSince, usageSince!.toIso8601String());
    }
  }

  Future<void> resetUsage() async {
    usageIn = 0;
    usageOut = 0;
    usageSince = DateTime.now();
    _usageDirty = false;
    notifyListeners();
    final p = await _prefs;
    await p.setInt(_kUsageIn, 0);
    await p.setInt(_kUsageOut, 0);
    await p.setString(_kUsageSince, usageSince!.toIso8601String());
  }
}
