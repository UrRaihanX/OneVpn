class VpnServer {
  final String path;
  final String sha;
  final String name;
  final String country;
  final String countryCode;
  final String flag;
  final String protocol;
  final String rawUrl;
  final int? pingMs;
  final String source;

  const VpnServer({
    required this.path,
    required this.sha,
    required this.name,
    required this.country,
    required this.countryCode,
    required this.flag,
    required this.protocol,
    required this.rawUrl,
    this.pingMs,
    this.source = '',
  });

  String get id => path;

  /// Server address without the port, parsed from the profile name
  /// ("199.58.83.11:53" -> "199.58.83.11").
  String get host => hostFromName(name);

  static String hostFromName(String name) {
    final ip = RegExp(r'\b(\d{1,3}(?:\.\d{1,3}){3})\b').firstMatch(name);
    if (ip != null) return ip.group(1)!;
    final hostPort = RegExp(r'^([^\s:]+):\d{1,5}$').firstMatch(name.trim());
    if (hostPort != null) return hostPort.group(1)!;
    return name.trim();
  }

  VpnServer copyWith({
    String? protocol,
    int? pingMs,
    bool clearPing = false,
  }) {
    return VpnServer(
      path: path,
      sha: sha,
      name: name,
      country: country,
      countryCode: countryCode,
      flag: flag,
      protocol: protocol ?? this.protocol,
      rawUrl: rawUrl,
      pingMs: clearPing ? null : (pingMs ?? this.pingMs),
      source: source,
    );
  }

  Map<String, dynamic> toJson() => {
        'path': path,
        'sha': sha,
        'name': name,
        'country': country,
        'countryCode': countryCode,
        'flag': flag,
        'protocol': protocol,
        'rawUrl': rawUrl,
        'pingMs': pingMs,
        'source': source,
      };

  factory VpnServer.fromJson(Map<String, dynamic> json) => VpnServer(
        path: json['path'] as String? ?? '',
        sha: json['sha'] as String? ?? '',
        name: json['name'] as String? ?? 'Unknown Server',
        country: json['country'] as String? ?? 'Global',
        countryCode: json['countryCode'] as String? ?? 'UN',
        flag: json['flag'] as String? ?? '🌐',
        protocol: json['protocol'] as String? ?? 'AUTO',
        rawUrl: json['rawUrl'] as String? ?? '',
        pingMs: json['pingMs'] as int?,
        source: json['source'] as String? ?? '',
      );
}
