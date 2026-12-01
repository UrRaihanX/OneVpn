import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'screens/shell.dart';
import 'services/vpn_controller.dart';
import 'services/vpn_scope.dart';
import 'theme/app_theme.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final controller = VpnController();
  // Load preferences before the first frame so the theme does not flash.
  await controller.settings.load();
  runApp(OneVpnApp(controller: controller));
}

class OneVpnApp extends StatefulWidget {
  final VpnController controller;
  const OneVpnApp({super.key, required this.controller});

  @override
  State<OneVpnApp> createState() => _OneVpnAppState();
}

class _OneVpnAppState extends State<OneVpnApp> {
  @override
  void dispose() {
    widget.controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return VpnScope(
      controller: widget.controller,
      child: Builder(
        builder: (context) {
          // Rebuilds when settings (theme) change.
          final ctrl = VpnScope.of(context);
          return MaterialApp(
            title: 'OneVPN',
            debugShowCheckedModeBanner: false,
            theme: OneVpnTheme.light,
            darkTheme: OneVpnTheme.dark,
            themeMode: ctrl.settings.themeMode,
            builder: (context, child) {
              final isDark = Theme.of(context).brightness == Brightness.dark;
              final t = context.ov;
              return AnnotatedRegion<SystemUiOverlayStyle>(
                value: SystemUiOverlayStyle(
                  statusBarColor: Colors.transparent,
                  statusBarIconBrightness:
                      isDark ? Brightness.light : Brightness.dark,
                  systemNavigationBarColor: t.bg,
                  systemNavigationBarIconBrightness:
                      isDark ? Brightness.light : Brightness.dark,
                ),
                child: child ?? const SizedBox.shrink(),
              );
            },
            home: const AppShell(),
          );
        },
      ),
    );
  }
}
