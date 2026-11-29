import 'package:flutter/material.dart';

import '../theme/app_theme.dart';
import '../widgets/ov_widgets.dart';

class AboutScreen extends StatelessWidget {
  const AboutScreen({super.key});

  static const String version = '1.1.0';

  static const List<({String q, String a})> _help = [
    (
      q: 'Connection times out',
      a: 'Free public servers go offline often. Go to Servers, run the latency check, '
          'and pick one with a measured time. "Connect to fastest" does this for you.',
    ),
    (
      q: 'No servers in the list',
      a: 'OneVPN reads .ovpn files from the GitHub repository set in Settings. '
          'Check the owner, repository and branch, then pull down on the Servers tab to sync.',
    ),
    (
      q: 'Login rejected',
      a: 'The server wants a username and password. Add them under Settings, '
          'Server source. Public servers use vpn / vpn automatically.',
    ),
    (
      q: 'Is my traffic really protected?',
      a: 'When the status reads PROTECTED the Android VPN tunnel is up. Your public IP '
          'on the Connect tab should change. For a stricter guarantee turn on '
          'Always-on VPN and "Block connections without VPN" in Android settings.',
    ),
    (
      q: 'Can I exclude apps from the VPN?',
      a: 'Not yet. Per-app routing needs a list of installed apps and is not built in.',
    ),
  ];

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Scaffold(
      appBar: AppBar(
        title: Text('About',
            style: OvText.mono(t.text, size: 18, weight: FontWeight.w700)),
      ),
      body: ListView(
        padding: const EdgeInsets.only(bottom: OvSpace.xxl),
        children: [
          Padding(
            padding: const EdgeInsets.all(OvSpace.gutter),
            child: Row(
              children: [
                ClipRRect(
                  borderRadius: OvRadius.smAll,
                  child: Image.asset(
                    'assets/images/logo.png',
                    width: 56,
                    height: 56,
                    fit: BoxFit.cover,
                    excludeFromSemantics: true,
                  ),
                ),
                const SizedBox(width: OvSpace.lg),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('ONEVPN',
                          style: OvText.mono(t.text,
                              size: 20, weight: FontWeight.w700, spacing: 3)),
                      Text('Version $version',
                          style: OvText.mono(t.textDim, size: 12)),
                    ],
                  ),
                ),
              ],
            ),
          ),
          const ReadoutRow(label: 'Engine', value: 'OpenVPN'),
          const ReadoutRow(label: 'Platform', value: 'Android'),
          const ReadoutRow(label: 'Servers', value: 'GitHub .ovpn sync'),
          const SectionLabel('How it works'),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: OvSpace.gutter),
            child: Text(
              'OneVPN is a client. It downloads OpenVPN profiles from a GitHub '
              'repository, removes script directives from them, and hands them to '
              'the OpenVPN engine. It has no account system and keeps favorites, '
              'recent servers and data usage only on this device.',
              style: OvText.sans(t.textDim, size: 14),
            ),
          ),
          const SectionLabel('Help'),
          for (final h in _help)
            Theme(
              data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
              child: Container(
                decoration: BoxDecoration(
                  border: Border(bottom: BorderSide(color: t.line)),
                ),
                child: ExpansionTile(
                  tilePadding:
                      const EdgeInsets.symmetric(horizontal: OvSpace.gutter),
                  childrenPadding: const EdgeInsets.fromLTRB(
                    OvSpace.gutter,
                    0,
                    OvSpace.gutter,
                    OvSpace.lg,
                  ),
                  expandedCrossAxisAlignment: CrossAxisAlignment.start,
                  iconColor: t.signal,
                  collapsedIconColor: t.textDim,
                  title: Text(h.q,
                      style: OvText.sans(t.text, size: 15, weight: FontWeight.w500)),
                  children: [
                    Text(h.a, style: OvText.sans(t.textDim, size: 14)),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}
