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
}
