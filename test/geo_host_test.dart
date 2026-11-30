import 'package:flutter_test/flutter_test.dart';
import 'package:onevpn/models/vpn_server.dart';
import 'package:onevpn/services/geo_service.dart';

void main() {
  group('VpnServer.hostFromName', () {
    test('strips the port from an IPv4 name', () {
      expect(VpnServer.hostFromName('199.58.83.11:53'), '199.58.83.11');
    });
    test('finds an IPv4 inside a longer name', () {
      expect(VpnServer.hostFromName('vpngate 219.100.37.5 tcp'), '219.100.37.5');
    });
    test('strips the port from a hostname', () {
      expect(VpnServer.hostFromName('vpn.example.com:1194'), 'vpn.example.com');
    });
    test('keeps other names as they are', () {
      expect(VpnServer.hostFromName('Tokyo 1'), 'Tokyo 1');
    });
  });

  group('GeoService.parseGeoResponse', () {
    test('parses a list', () {
      final out = GeoService.parseGeoResponse(
          '[{"ip":"1.1.1.1","city":"Sydney"},{"ip":"8.8.8.8","city":""}]');
      expect(out, {'1.1.1.1': 'Sydney', '8.8.8.8': ''});
    });
    test('parses a single object and treats nil as empty', () {
      expect(GeoService.parseGeoResponse('{"ip":"9.9.9.9","city":"nil"}'),
          {'9.9.9.9': ''});
    });
    test('ignores garbage', () {
      expect(GeoService.parseGeoResponse('<html>'), isEmpty);
      expect(GeoService.parseGeoResponse('[1,2]'), isEmpty);
    });
  });
}
