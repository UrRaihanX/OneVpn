import 'package:flutter/material.dart';
import 'package:openvpn_flutter/openvpn_flutter.dart';

import '../services/vpn_controller.dart';
import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import 'activity_screen.dart';
import 'home_screen.dart';
import 'onboarding_screen.dart';
import 'server_list_screen.dart';
import 'settings_screen.dart';

/// Root of the signed-in app: onboarding gate, four tabs, lifecycle hooks and
/// connection toasts.
class AppShell extends StatefulWidget {
  const AppShell({super.key});

  @override
  State<AppShell> createState() => _AppShellState();
}

class _AppShellState extends State<AppShell> with WidgetsBindingObserver {
  late final VpnController _ctrl;
  int _tab = 0;
  VPNStage _prevStage = VPNStage.disconnected;

  @override
  void initState() {
    super.initState();
    _ctrl = VpnScope.read(context);
    WidgetsBinding.instance.addObserver(this);
    _ctrl.addListener(_onController);
    _ctrl.init();
  }

  @override
  void dispose() {
    _ctrl.removeListener(_onController);
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    _ctrl.appInForeground = state == AppLifecycleState.resumed;
    if (state == AppLifecycleState.resumed) {
      // Pick up added/edited/deleted .ovpn files when returning to the app.
      _ctrl.syncServers();
    } else if (state == AppLifecycleState.paused) {
      _ctrl.flushUsage();
    }
  }

  void _toast(String message) {
    if (!mounted) return;
    final m = ScaffoldMessenger.of(context);
    m.hideCurrentSnackBar();
    m.showSnackBar(SnackBar(content: Text(message)));
  }

  void _onController() {
    final stage = _ctrl.stage;
    if (stage != _prevStage) {
      if (stage.isConnected) {
        final s = _ctrl.selectedServer;
        _toast('Connected${s == null ? '' : ' to ${s.country}'}');
      } else if (_prevStage == VPNStage.connected && stage.isDisconnected) {
        _toast('Disconnected');
      } else if (stage == VPNStage.reconnect) {
        _toast('Connection dropped. Reconnecting…');
      }
      _prevStage = stage;
    }
  }

  void _goTo(int i) => setState(() => _tab = i);

  @override
  Widget build(BuildContext context) {
    final ctrl = VpnScope.of(context);
    final t = context.ov;

    if (!ctrl.settings.onboardingDone) {
      return const OnboardingScreen();
    }

    return PopScope(
      canPop: _tab == 0,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _goTo(0);
      },
      child: Scaffold(
        body: SafeArea(
          bottom: false,
          child: IndexedStack(
            index: _tab,
            children: [
              HomeScreen(
                onOpenServers: () => _goTo(1),
                onOpenActivity: () => _goTo(2),
                onOpenSettings: () => _goTo(3),
              ),
              ServerListScreen(onPicked: () => _goTo(0)),
              const ActivityScreen(),
              const SettingsScreen(),
            ],
          ),
        ),
        bottomNavigationBar: _BottomBar(
          index: _tab,
          onChanged: _goTo,
          background: t.bg,
        ),
      ),
    );
  }
}

class _BottomBar extends StatelessWidget {
  final int index;
  final ValueChanged<int> onChanged;
  final Color background;

  const _BottomBar({
    required this.index,
    required this.onChanged,
    required this.background,
  });

  static const _items = <({String label, IconData icon, IconData active})>[
    (label: 'CONNECT', icon: Icons.shield_outlined, active: Icons.shield),
    (label: 'SERVERS', icon: Icons.language_rounded, active: Icons.public),
    (
      label: 'ACTIVITY',
      icon: Icons.monitor_heart_outlined,
      active: Icons.monitor_heart
    ),
    (label: 'SETTINGS', icon: Icons.tune_rounded, active: Icons.tune_rounded),
  ];

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Container(
      decoration: BoxDecoration(
        color: background,
        border: Border(top: BorderSide(color: t.line)),
      ),
      child: SafeArea(
        top: false,
        child: SizedBox(
          height: 64,
          child: Row(
            children: [
              for (var i = 0; i < _items.length; i++)
                Expanded(
                  child: Semantics(
                    button: true,
                    selected: i == index,
                    label: _items[i].label.toLowerCase(),
                    child: InkWell(
                      onTap: () => onChanged(i),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.start,
                        children: [
                          AnimatedContainer(
                            duration: OvMotion.base,
                            curve: OvMotion.curve,
                            height: 2,
                            margin: EdgeInsets.symmetric(
                              horizontal: i == index ? 14 : 36,
                            ),
                            color: i == index ? t.signal : Colors.transparent,
                          ),
                          const Spacer(),
                          Icon(
                            i == index ? _items[i].active : _items[i].icon,
                            size: 22,
                            color: i == index ? t.signal : t.textDim,
                          ),
                          const SizedBox(height: 3),
                          Text(
                            _items[i].label,
                            style: OvText.mono(
                              i == index ? t.signal : t.textDim,
                              size: 10,
                              weight: FontWeight.w700,
                              spacing: 0.8,
                            ),
                          ),
                          const SizedBox(height: 8),
                        ],
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}
