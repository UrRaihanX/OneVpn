import 'package:flutter_test/flutter_test.dart';
import 'package:onevpn/services/github_server_service.dart';

void main() {
  group('GitHubServerService validation & parsing', () {
    test('validates GitHub owner/repo segments strictly', () {
      expect(GitHubServerService.isValidGitHubSegment('UrRaihanX'), isTrue);
      expect(GitHubServerService.isValidGitHubSegment('OneVpn-Server_1.0'), isTrue);
      expect(GitHubServerService.isValidGitHubSegment(''), isFalse);
      expect(GitHubServerService.isValidGitHubSegment('..'), isFalse);
      expect(GitHubServerService.isValidGitHubSegment('owner/evil?x=1'), isFalse);
    });

    test('extracts remote host and port cleanly', () {
      const cfg = 'client\ndev tun\nproto udp\nremote 203.0.113.10 1194\n';
      final ep = GitHubServerService.extractRemoteEndpoint(cfg);
      expect(ep, isNotNull);
      expect(ep!.host, '203.0.113.10');
      expect(ep.port, 1194);
      expect(GitHubServerService.extractProtocolFromConfig(cfg, 'AUTO'), 'UDP');
    });

    test('strips dangerous script directives and avoids unconditional BF-CBC', () {
      const raw = '''
client
dev tun
proto udp
remote vpn.example.com 1194
script-security 2
up /tmp/evil.sh
plugin /usr/lib/evil.so
''';
      final sanitized = GitHubServerService.sanitizeAndPrepareOvpn(raw);
      expect(sanitized.contains('script-security'), isFalse);
      expect(sanitized.contains('up /tmp/evil.sh'), isFalse);
      expect(sanitized.contains('plugin '), isFalse);
      expect(sanitized.contains('BF-CBC'), isFalse);
      expect(sanitized.contains('data-ciphers AES-256-GCM'), isTrue);
    });

    test('preserves BF-CBC only when explicitly requested by legacy config', () {
      const legacy = 'client\nremote 198.51.100.5 1195\ncipher BF-CBC\n';
      final prepared = GitHubServerService.sanitizeAndPrepareOvpn(legacy);
      expect(prepared.contains('BF-CBC'), isTrue);
      expect(prepared.contains('data-ciphers-fallback BF-CBC'), isTrue);
    });

    test('throws FormatException when remote directive is missing', () {
      expect(
        () => GitHubServerService.sanitizeAndPrepareOvpn('client\ndev tun\n'),
        throwsFormatException,
      );
    });
  });


  group('data branch support', () {
    test('validates branch names', () {
      expect(GitHubServerService.isValidGitHubBranch('data'), isTrue);
      expect(GitHubServerService.isValidGitHubBranch('feature/servers-1.0'), isTrue);
      expect(GitHubServerService.isValidGitHubBranch('HEAD'), isTrue);
      expect(GitHubServerService.isValidGitHubBranch(''), isFalse);
      expect(GitHubServerService.isValidGitHubBranch('a..b'), isFalse);
      expect(GitHubServerService.isValidGitHubBranch('/data'), isFalse);
      expect(GitHubServerService.isValidGitHubBranch('data/'), isFalse);
      expect(GitHubServerService.isValidGitHubBranch('da ta'), isFalse);
      expect(GitHubServerService.defaultBranch, 'data');
    });

    test('builds raw URLs with the branch, never HEAD', () {
      final url = GitHubServerService.rawFileUrl(
        'UrRaihanX',
        'OneVpnServer',
        'data',
        'configs/106_159_47_126_1270_tcp.ovpn',
      );
      expect(
        url,
        'https://raw.githubusercontent.com/UrRaihanX/OneVpnServer/data/configs/106_159_47_126_1270_tcp.ovpn',
      );
      expect(url.contains('/HEAD/'), isFalse);
    });

    test('normalizes config paths with or without configs/ prefix', () {
      expect(GitHubServerService.normalizeConfigPath('a.ovpn'), 'configs/a.ovpn');
      expect(GitHubServerService.normalizeConfigPath('configs/a.ovpn'), 'configs/a.ovpn');
      expect(GitHubServerService.normalizeConfigPath('/configs/a.ovpn'), 'configs/a.ovpn');
    });

    test('parses servers_meta.json schema', () {
      const body = '''
{"app":"OneVPN","last_updated_unix":1795921840,"total_servers":3,
 "cdn_base_url":"https://cdn.jsdelivr.net/gh/UrRaihanX/OneVpnServer@data",
 "servers":[
  {"id":"riseup_199_58_83_9_53_udp","ip":"199.58.83.9","port":53,"protocol":"udp",
   "country":"Canada","country_code":"CA","flag_emoji":"CA","source":"riseup",
   "username":"","password":"","config_path":"configs/riseup_199_58_83_9_53_udp.ovpn",
   "config_url":"https://cdn.jsdelivr.net/gh/UrRaihanX/OneVpnServer@data/configs/riseup_199_58_83_9_53_udp.ovpn"},
  {"id":"x","ip":"106.159.47.126","port":1270,"protocol":"tcp","country":"Japan",
   "country_code":"jp","source":"VPNGate","config_path":"106_159_47_126_1270_tcp.ovpn"},
  {"id":"bad","ip":"1.1.1.1","port":1,"protocol":"tcp","config_path":"configs/readme.txt"}
 ]}
''';
      final servers = GitHubServerService.parseServersJson(
        body,
        owner: 'UrRaihanX',
        repo: 'OneVpnServer',
        branch: 'data',
        prevPingByPath: const {'configs/riseup_199_58_83_9_53_udp.ovpn': 42},
      );
      expect(servers.length, 2);

      final a = servers[0];
      expect(a.path, 'configs/riseup_199_58_83_9_53_udp.ovpn');
      expect(a.name, '199.58.83.9:53');
      expect(a.country, 'Canada');
      expect(a.countryCode, 'CA');
      expect(a.protocol, 'UDP');
      expect(a.source, 'riseup');
      expect(a.pingMs, 42);
      expect(
        a.rawUrl,
        'https://raw.githubusercontent.com/UrRaihanX/OneVpnServer/data/configs/riseup_199_58_83_9_53_udp.ovpn',
      );

      final b = servers[1];
      expect(b.path, 'configs/106_159_47_126_1270_tcp.ovpn');
      expect(b.countryCode, 'JP');
      expect(b.protocol, 'TCP');
      expect(b.source, 'VPNGate');
      expect(b.rawUrl.contains('/data/configs/'), isTrue);
    });

    test('returns empty list for empty or non-server JSON', () {
      expect(
        GitHubServerService.parseServersJson(
          '{"servers":[]}',
          owner: 'o',
          repo: 'r',
          branch: 'data',
        ),
        isEmpty,
      );
      expect(
        GitHubServerService.parseServersJson('42', owner: 'o', repo: 'r', branch: 'data'),
        isEmpty,
      );
    });

    test('detects proto tcp-client as TCP', () {
      const cfg = 'client\nproto tcp-client\nremote 199.58.83.11 53\n';
      expect(GitHubServerService.extractProtocolFromConfig(cfg, 'AUTO'), 'TCP');
    });
  });
}
