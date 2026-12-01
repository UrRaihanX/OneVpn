import 'dart:io';

/// Pure helpers that adjust an already-sanitized .ovpn profile before it is
/// handed to the engine. Kept free of Flutter and platform channels so they
/// can be unit tested.
class OvpnTuning {
  /// Built-in resolver presets. Keys are persisted, do not rename.
  static const Map<String, List<String>> dnsPresets = {
    'cloudflare': ['1.1.1.1', '1.0.0.1'],
    'google': ['8.8.8.8', '8.8.4.4'],
    'quad9': ['9.9.9.9', '149.112.112.112'],
    'adguard': ['94.140.14.14', '94.140.15.15'],
  };

  /// Parses a comma/space separated list and keeps only valid IP addresses.
  /// Order is preserved, duplicates are dropped, at most [max] entries.
  static List<String> parseDnsList(String raw, {int max = 4}) {
    final out = <String>[];
    for (final part in raw.split(RegExp(r'[\s,;]+'))) {
      final p = part.trim();
      if (p.isEmpty) continue;
      if (InternetAddress.tryParse(p) == null) continue;
      if (out.contains(p)) continue;
      out.add(p);
      if (out.length >= max) break;
    }
    return out;
  }

  /// True when [raw] is non-empty and every entry is a valid IP address.
  static bool isValidDnsList(String raw) {
    final parts = raw
        .split(RegExp(r'[\s,;]+'))
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .toList();
    if (parts.isEmpty) return false;
    return parts.every((p) => InternetAddress.tryParse(p) != null);
  }

  /// Appends `dhcp-option DNS <ip>` for each server that the profile does not
  /// already declare. Returns [config] unchanged when [servers] is empty.
  static String applyDns(String config, List<String> servers) {
    if (servers.isEmpty) return config;
    final existing = RegExp(
      r'^\s*dhcp-option\s+DNS6?\s+(\S+)',
      multiLine: true,
      caseSensitive: false,
    ).allMatches(config).map((m) => m.group(1)).toSet();

    final buf = StringBuffer(config.trimRight());
    buf.write('\n');
    for (final s in servers) {
      if (existing.contains(s)) continue;
      buf.write('dhcp-option DNS $s\n');
    }
    return buf.toString();
  }
}
