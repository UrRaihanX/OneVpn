import 'package:flutter/material.dart';

import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import '../widgets/ov_widgets.dart';

/// Three short pages. The last one asks for the VPN permission with context,
/// so the system dialog is not a surprise on first connect.
class OnboardingScreen extends StatefulWidget {
  const OnboardingScreen({super.key});

  @override
  State<OnboardingScreen> createState() => _OnboardingScreenState();
}

class _OnboardingScreenState extends State<OnboardingScreen> {
  final PageController _page = PageController();
  int _index = 0;
  bool _asking = false;
  bool _denied = false;

  static const _pages = <({String tag, String title, String body})>[
    (
      tag: '01  TUNNEL',
      title: 'One tap.\nEncrypted tunnel.',
      body:
          'OneVPN routes your phone\'s traffic through an OpenVPN server so your '
          'network and the sites you visit see the server\'s address, not yours.',
    ),
    (
      tag: '02  SERVERS',
      title: 'Servers that\nupdate themselves.',
      body:
          'The server list is synced from a GitHub repository. Add or remove a '
          '.ovpn file there and the app follows. Test latency and let OneVPN '
          'pick the fastest.',
    ),
    (
      tag: '03  PERMISSION',
      title: 'Android will ask\nfor VPN access.',
      body:
          'Android requires your approval before any app can create a VPN. '
          'OneVPN uses it only to run the tunnel. It has no accounts, and '
          'favorites and usage stay on this device.',
    ),
  ];

  @override
  void dispose() {
    _page.dispose();
    super.dispose();
  }

  Future<void> _finish({required bool askPermission}) async {
    final c = VpnScope.read(context);
    if (askPermission) {
      setState(() {
        _asking = true;
        _denied = false;
      });
      final ok = await c.requestVpnPermission();
      if (!mounted) return;
      if (!ok) {
        setState(() {
          _asking = false;
          _denied = true;
        });
        return;
      }
    }
    await c.settings.completeOnboarding();
  }

  void _next() {
    if (_index < _pages.length - 1) {
      _page.nextPage(duration: OvMotion.base, curve: OvMotion.curve);
    } else {
      _finish(askPermission: true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final last = _index == _pages.length - 1;

    return Scaffold(
      body: SafeArea(
        child: Column(
          children: [
            Align(
              alignment: Alignment.centerRight,
              child: Padding(
                padding: const EdgeInsets.all(OvSpace.sm),
                child: TextButton(
                  onPressed: _asking ? null : () => _finish(askPermission: false),
                  style: TextButton.styleFrom(
                    minimumSize: const Size(OvSpace.touch, OvSpace.touch),
                    foregroundColor: t.textDim,
                  ),
                  child: Text('SKIP',
                      style: OvText.mono(t.textDim,
                          size: 12, weight: FontWeight.w700, spacing: 1)),
                ),
              ),
            ),
            Expanded(
              child: PageView.builder(
                controller: _page,
                itemCount: _pages.length,
                onPageChanged: (i) => setState(() => _index = i),
                itemBuilder: (context, i) {
                  final p = _pages[i];
                  return Padding(
                    padding:
                        const EdgeInsets.symmetric(horizontal: OvSpace.gutter),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Text(p.tag, style: OvText.label(t.signal)),
                        const SizedBox(height: OvSpace.lg),
                        Text(
                          p.title,
                          style: OvText.mono(t.text,
                              size: 30, weight: FontWeight.w700, height: 1.2),
                        ),
                        const SizedBox(height: OvSpace.xl),
                        Text(p.body, style: OvText.sans(t.textDim, size: 16, height: 1.5)),
                        if (i == _pages.length - 1 && _denied) ...[
                          const SizedBox(height: OvSpace.xl),
                          const Notice(
                            level: NoticeLevel.warn,
                            title: 'PERMISSION NOT GRANTED',
                            body:
                                'You can connect anyway and Android will ask again at that moment.',
                          ),
                        ],
                      ],
                    ),
                  );
                },
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(OvSpace.gutter),
              child: Column(
                children: [
                  Row(
                    mainAxisAlignment: MainAxisAlignment.start,
                    children: [
                      for (var i = 0; i < _pages.length; i++)
                        AnimatedContainer(
                          duration: OvMotion.base,
                          curve: OvMotion.curve,
                          margin: const EdgeInsets.only(right: OvSpace.sm),
                          width: i == _index ? 28 : 10,
                          height: 3,
                          color: i == _index ? t.signal : t.line,
                        ),
                    ],
                  ),
                  const SizedBox(height: OvSpace.xl),
                  OvButton(
                    label: last ? 'ALLOW VPN ACCESS' : 'CONTINUE',
                    icon: last ? Icons.lock_open_rounded : null,
                    loading: _asking,
                    onPressed: _next,
                  ),
                  if (last && _denied) ...[
                    const SizedBox(height: OvSpace.sm),
                    OvButton(
                      label: 'CONTINUE ANYWAY',
                      primary: false,
                      onPressed: () => _finish(askPermission: false),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
