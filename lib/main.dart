import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'screens/home_screen.dart';
import 'theme/app_theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: Brightness.light,
      systemNavigationBarColor: OneVpnColors.bgDark,
      systemNavigationBarIconBrightness: Brightness.light,
    ),
  );
  runApp(const OneVpnApp());
}

class OneVpnApp extends StatelessWidget {
  const OneVpnApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'OneVPN',
      debugShowCheckedModeBanner: false,
      theme: OneVpnTheme.dark,
      home: const HomeScreen(),
    );
  }
}
