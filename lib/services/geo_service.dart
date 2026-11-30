import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

/// Looks up the city of a server IP with the free GeoJS API
/// (https://get.geojs.io) and caches results on the device.
///
/// Only the *server* addresses are sent, never the user's own address.
/// Lookups are lazy: the UI asks only for servers it is about to show.
class GeoService extends ChangeNotifier {
  static const String _kCache = 'ov_geo_cache_v1';
  static const String _base = 'https://get.geojs.io/v1/ip/geo';
  static const int _batchSize = 20;
  static const int _maxCache = 1500;

  final http.Client _client = http.Client();
  final Map<String, String> _cache = {};
  final Set<String> _queue = {};
  final Set<String> _skip = {}; // failed or unknown this session
  bool _loaded = false;
  bool _busy = false;
  bool _disposed = false;

  /// City name, or null when unknown / not looked up yet.
  String? cityFor(String host) {
    final c = _cache[host];
    return (c == null || c.isEmpty) ? null : c;
  }

  Future<void> load() async {
    if (_loaded) return;
    try {
      final p = await SharedPreferences.getInstance();
      final raw = p.getString(_kCache);
      if (raw != null) {
        final decoded = jsonDecode(raw);
        if (decoded is Map) {
          decoded.forEach((k, v) {
            if (k is String && v is String) _cache[k] = v;
          });
        }
      }
    } catch (_) {}
    _loaded = true;
  }

  /// Queues lookups for any IPs not cached yet. Hostnames are ignored.
  void request(Iterable<String> hosts) {
    for (final h in hosts) {
      if (_cache.containsKey(h) || _skip.contains(h)) continue;
      if (InternetAddress.tryParse(h) == null) continue;
      _queue.add(h);
    }
    if (_queue.isNotEmpty && !_busy) unawaited(_drain());
  }

  Future<void> _drain() async {
    _busy = true;
    try {
      await load();
      while (_queue.isNotEmpty && !_disposed) {
        final batch = _queue.take(_batchSize).toList();
        _queue.removeAll(batch);
        await _lookup(batch);
        if (!_disposed) notifyListeners();
      }
    } finally {
      _busy = false;
    }
  }

  Future<void> _lookup(List<String> ips) async {
    Map<String, String> found = {};
    try {
      final res = await _client
          .get(Uri.parse('$_base.json?ip=${ips.join(',')}'))
          .timeout(const Duration(seconds: 12));
      if (res.statusCode == 200) found = parseGeoResponse(res.body);
    } catch (_) {}

    // Batch gave nothing usable: fall back to one request per address.
    if (found.isEmpty) {
      for (final ip in ips) {
        try {
          final res = await _client
              .get(Uri.parse('$_base/$ip.json'))
              .timeout(const Duration(seconds: 8));
          if (res.statusCode == 200) found.addAll(parseGeoResponse(res.body));
        } catch (_) {
          break; // offline or blocked: stop, retry next session
        }
      }
    }

    for (final ip in ips) {
      if (found.containsKey(ip)) {
        _cache[ip] = found[ip]!;
      } else {
        _skip.add(ip);
      }
    }
    await _save();
  }

  Future<void> _save() async {
    try {
      while (_cache.length > _maxCache) {
        _cache.remove(_cache.keys.first);
      }
      final p = await SharedPreferences.getInstance();
      await p.setString(_kCache, jsonEncode(_cache));
    } catch (_) {}
  }

  /// Parses a GeoJS reply (one object or a list) into ip -> city.
  /// An empty string means the API answered but has no city for that IP.
  @visibleForTesting
  static Map<String, String> parseGeoResponse(String body) {
    final out = <String, String>{};
    dynamic decoded;
    try {
      decoded = jsonDecode(body);
    } catch (_) {
      return out;
    }
    final items = decoded is List ? decoded : [decoded];
    for (final item in items) {
      if (item is! Map) continue;
      final ip = item['ip'];
      if (ip is! String) continue;
      var city = (item['city'] ?? '').toString().trim();
      final lower = city.toLowerCase();
      if (lower == 'nil' || lower == 'null' || lower == 'unknown') city = '';
      out[ip] = city;
    }
    return out;
  }

  @override
  void dispose() {
    _disposed = true;
    _client.close();
    super.dispose();
  }
}
