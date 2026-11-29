import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../services/vpn_controller.dart';
import '../theme/app_theme.dart';

class SettingsScreen extends StatefulWidget {
  final VpnController controller;

  const SettingsScreen({super.key, required this.controller});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  final _ownerCtrl = TextEditingController();
  final _repoCtrl = TextEditingController();
  final _branchCtrl = TextEditingController();
  final _userCtrl = TextEditingController();
  final _passCtrl = TextEditingController();
  bool _loaded = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final repo = await widget.controller.serverService.getRepoConfig();
    final creds = await widget.controller.getSavedCredentials();
    if (!mounted) return;
    _ownerCtrl.text = repo.owner;
    _repoCtrl.text = repo.repo;
    _branchCtrl.text = repo.branch;
    _userCtrl.text = creds.username;
    _passCtrl.text = creds.password;
    setState(() => _loaded = true);
  }

  @override
  void dispose() {
    _ownerCtrl.dispose();
    _repoCtrl.dispose();
    _branchCtrl.dispose();
    _userCtrl.dispose();
    _passCtrl.dispose();
    super.dispose();
  }

  Future<void> _saveSettings() async {
    try {
      await widget.controller.serverService.saveRepoConfig(
        _ownerCtrl.text,
        _repoCtrl.text,
        branch: _branchCtrl.text,
      );
    } on FormatException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(e.message)),
      );
      return;
    }
    await widget.controller.saveCredentials(_userCtrl.text, _passCtrl.text);
    await widget.controller.syncServers(force: true);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('Settings saved & servers synced from GitHub.')),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Settings & Logs')),
      body: !_loaded
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.all(16),
              children: [
                _SectionCard(
                  title: 'GitHub Server Repository',
                  subtitle:
                      'OneVPN automatically adds, updates, and deletes servers whenever .ovpn files change here.',
                  child: Column(
                    children: [
                      _InputField(controller: _ownerCtrl, label: 'GitHub Username / Owner'),
                      const SizedBox(height: 10),
                      _InputField(controller: _repoCtrl, label: 'Repository Name'),
                      const SizedBox(height: 10),
                      _InputField(controller: _branchCtrl, label: 'Branch (default: data)'),
                    ],
                  ),
                ),
                const SizedBox(height: 14),
                _SectionCard(
                  title: 'OpenVPN Auth Credentials (Optional)',
                  subtitle:
                      'Leave blank for certificate-only or public servers (defaults to vpn/vpn if prompted).',
                  child: Column(
                    children: [
                      _InputField(controller: _userCtrl, label: 'Username'),
                      const SizedBox(height: 10),
                      _InputField(controller: _passCtrl, label: 'Password', obscure: true),
                    ],
                  ),
                ),
                const SizedBox(height: 14),
                SizedBox(
                  width: double.infinity,
                  height: 50,
                  child: ElevatedButton.icon(
                    style: ElevatedButton.styleFrom(
                      backgroundColor: OneVpnColors.cyan,
                      foregroundColor: OneVpnColors.bgDark,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                    onPressed: _saveSettings,
                    icon: const Icon(Icons.save_rounded),
                    label: const Text(
                      'Save & Sync Now',
                      style: TextStyle(fontWeight: FontWeight.w800),
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                _SectionCard(
                  title: 'System Protection',
                  subtitle: 'Enable Android Always-On VPN & Block connections without VPN.',
                  child: SizedBox(
                    width: double.infinity,
                    child: OutlinedButton.icon(
                      style: OutlinedButton.styleFrom(
                        foregroundColor: OneVpnColors.cyan,
                        side: const BorderSide(color: OneVpnColors.border),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(12),
                        ),
                      ),
                      onPressed: () => widget.controller.openSystemVpnSettings(),
                      icon: const Icon(Icons.shield_outlined),
                      label: const Text('Open Android Kill Switch Settings'),
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                AnimatedBuilder(
                  animation: widget.controller,
                  builder: (context, _) {
                    final logs = widget.controller.logs;
                    return _SectionCard(
                      title: 'Connection Logs (${logs.length})',
                      subtitle: 'Useful for debugging .ovpn server issues.',
                      trailing: IconButton(
                        tooltip: 'Copy Logs',
                        onPressed: logs.isEmpty
                            ? null
                            : () {
                                Clipboard.setData(ClipboardData(text: logs.join('\n')));
                                ScaffoldMessenger.of(context).showSnackBar(
                                  const SnackBar(content: Text('Logs copied to clipboard')),
                                );
                              },
                        icon: const Icon(Icons.copy_rounded, size: 18),
                      ),
                      child: Container(
                        height: 170,
                        width: double.infinity,
                        padding: const EdgeInsets.all(10),
                        decoration: BoxDecoration(
                          color: OneVpnColors.bgDark,
                          borderRadius: BorderRadius.circular(12),
                          border: Border.all(color: OneVpnColors.border),
                        ),
                        child: logs.isEmpty
                            ? const Center(
                                child: Text(
                                  'No engine logs yet.',
                                  style: TextStyle(color: OneVpnColors.textMuted, fontSize: 12),
                                ),
                              )
                            : SingleChildScrollView(
                                reverse: true,
                                child: Text(
                                  logs.join('\n'),
                                  style: const TextStyle(
                                    fontFamily: 'monospace',
                                    fontSize: 11,
                                    color: OneVpnColors.textSecondary,
                                  ),
                                ),
                              ),
                      ),
                    );
                  },
                ),
              ],
            ),
    );
  }
}

class _SectionCard extends StatelessWidget {
  final String title;
  final String subtitle;
  final Widget child;
  final Widget? trailing;

  const _SectionCard({
    required this.title,
    required this.subtitle,
    required this.child,
    this.trailing,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: OneVpnColors.surface,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: OneVpnColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  title,
                  style: const TextStyle(
                    color: OneVpnColors.textPrimary,
                    fontSize: 15,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              if (trailing != null) trailing!,
            ],
          ),
          const SizedBox(height: 4),
          Text(
            subtitle,
            style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 12),
          ),
          const SizedBox(height: 12),
          child,
        ],
      ),
    );
  }
}

class _InputField extends StatelessWidget {
  final TextEditingController controller;
  final String label;
  final bool obscure;

  const _InputField({
    required this.controller,
    required this.label,
    this.obscure = false,
  });

  @override
  Widget build(BuildContext context) {
    return TextField(
      controller: controller,
      obscureText: obscure,
      style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 14),
      decoration: InputDecoration(
        labelText: label,
        labelStyle: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 13),
        filled: true,
        fillColor: OneVpnColors.bgDark,
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: OneVpnColors.border),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: OneVpnColors.border),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: OneVpnColors.cyan),
        ),
      ),
    );
  }
}
