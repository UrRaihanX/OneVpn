import 'package:flutter_test/flutter_test.dart';
import 'package:onevpn/services/ovpn_tuning.dart';
import 'package:onevpn/utils/format.dart';

void main() {
  group('OvpnTuning DNS', () {
    test('parses mixed separators and drops invalid or duplicate entries', () {
      expect(
        OvpnTuning.parseDnsList('1.1.1.1, 8.8.8.8;1.1.1.1  nope 2606:4700:4700::1111'),
        ['1.1.1.1', '8.8.8.8', '2606:4700:4700::1111'],
      );
    });

    test('caps the list length', () {
      expect(
        OvpnTuning.parseDnsList('1.1.1.1 1.0.0.1 8.8.8.8 8.8.4.4 9.9.9.9').length,
        4,
      );
    });

    test('validates lists strictly', () {
      expect(OvpnTuning.isValidDnsList('1.1.1.1, 8.8.8.8'), isTrue);
      expect(OvpnTuning.isValidDnsList(''), isFalse);
      expect(OvpnTuning.isValidDnsList('1.1.1.1, dns.google'), isFalse);
    });

    test('applyDns appends only missing resolvers', () {
      const cfg = 'client\nremote 1.2.3.4 1194\ndhcp-option DNS 1.1.1.1\n';
      final out = OvpnTuning.applyDns(cfg, ['1.1.1.1', '8.8.8.8']);
      expect('dhcp-option DNS 1.1.1.1'.allMatches(out).length, 1);
      expect(out.contains('dhcp-option DNS 8.8.8.8'), isTrue);
      expect(out.endsWith('\n'), isTrue);
    });

    test('applyDns leaves config untouched when no servers', () {
      const cfg = 'client\nremote 1.2.3.4 1194\n';
      expect(OvpnTuning.applyDns(cfg, const []), cfg);
    });

    test('adguard preset exists', () {
      expect(OvpnTuning.dnsPresets['adguard'], ['94.140.14.14', '94.140.15.15']);
    });

    test('presets are valid IPs', () {
      for (final servers in OvpnTuning.dnsPresets.values) {
        expect(OvpnTuning.isValidDnsList(servers.join(',')), isTrue);
      }
    });
  });

  group('Fmt', () {
    test('formats bytes', () {
      expect(Fmt.bytes(0), '0 B');
      expect(Fmt.bytes(512), '512 B');
      expect(Fmt.bytes(1536), '1.5 KB');
      expect(Fmt.bytes(5 * 1024 * 1024), '5.0 MB');
    });

    test('formats speed and bad input', () {
      expect(Fmt.speed(null), '0 B/s');
      expect(Fmt.speed(2048), '2.0 KB/s');
      expect(Fmt.bytesFromString('abc'), '0 B');
    });
  });
}
