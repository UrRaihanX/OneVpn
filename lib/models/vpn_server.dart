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
