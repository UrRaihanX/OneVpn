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
  bool _saving = false;
  bool _showPassword = false;

  @override
  void initState() { super.initState(); _load(); }
  Future<void> _load() async {
    final repo = await widget.controller.serverService.getRepoConfig();
    final creds = await widget.controller.getSavedCredentials();
    if (!mounted) return;
    _ownerCtrl.text = repo.owner; _repoCtrl.text = repo.repo; _branchCtrl.text = repo.branch;
    _userCtrl.text = creds.username; _passCtrl.text = creds.password;
    setState(() => _loaded = true);
  }
  @override
  void dispose() {
    _ownerCtrl.dispose(); _repoCtrl.dispose(); _branchCtrl.dispose();
    _userCtrl.dispose(); _passCtrl.dispose(); super.dispose();
  }

  Future<void> _saveSettings() async {
    if (_saving) return;
    setState(() => _saving = true);
    try {
      await widget.controller.serverService.saveRepoConfig(_ownerCtrl.text, _repoCtrl.text, branch: _branchCtrl.text);
      await widget.controller.saveCredentials(_userCtrl.text, _passCtrl.text);
      await widget.controller.syncServers(force: true);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Preferences saved. Server list refreshed.')));
    } on FormatException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    } catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('Could not save settings: $e')));
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Settings')),
    body: !_loaded ? const Center(child: CircularProgressIndicator()) : ListView(
      padding: const EdgeInsets.fromLTRB(18, 8, 18, 30),
      children: [
        const _SectionIntro(title: 'Your connection', subtitle: 'Manage the source of your VPN locations and sign-in details.'),
        _SettingsPanel(title: 'SERVER SOURCE', icon: Icons.hub_outlined, child: Column(children: [
          _Field(controller: _ownerCtrl, label: 'GitHub owner', icon: Icons.person_outline_rounded),
          const SizedBox(height: 10),
          _Field(controller: _repoCtrl, label: 'Repository name', icon: Icons.folder_open_outlined),
          const SizedBox(height: 10),
          _Field(controller: _branchCtrl, label: 'Branch', icon: Icons.account_tree_outlined),
          const SizedBox(height: 8),
          const Text('OneVPN automatically discovers .ovpn profiles and keeps this list in sync.', style: TextStyle(color: OneVpnColors.textMuted, fontSize: 11, height: 1.5)),
        ])),
        const SizedBox(height: 13),
        _SettingsPanel(title: 'SERVER AUTHENTICATION', icon: Icons.key_outlined, child: Column(children: [
          _Field(controller: _userCtrl, label: 'Username (optional)', icon: Icons.person_outline_rounded),
          const SizedBox(height: 10),
          TextField(controller: _passCtrl, obscureText: !_showPassword, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 13),
            decoration: InputDecoration(labelText: 'Password (optional)', prefixIcon: const Icon(Icons.lock_outline_rounded), suffixIcon: IconButton(onPressed: () => setState(() => _showPassword = !_showPassword), icon: Icon(_showPassword ? Icons.visibility_off_outlined : Icons.visibility_outlined)))),
          const SizedBox(height: 8),
          const Text('Credentials are stored using Android encrypted storage. Leave blank for certificate-only or public servers.', style: TextStyle(color: OneVpnColors.textMuted, fontSize: 11, height: 1.5)),
        ])),
        const SizedBox(height: 13),
        SizedBox(height: 50, child: FilledButton.icon(
          onPressed: _saving ? null : _saveSettings,
          style: FilledButton.styleFrom(backgroundColor: OneVpnColors.cyan, foregroundColor: OneVpnColors.bgDark, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
          icon: _saving ? const SizedBox(width: 17, height: 17, child: CircularProgressIndicator(strokeWidth: 2, color: OneVpnColors.bgDark)) : const Icon(Icons.save_outlined),
          label: Text(_saving ? 'SAVING…' : 'SAVE PREFERENCES & SYNC', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 0.6)),
        )),
        const SizedBox(height: 25),
        const _SectionIntro(title: 'Security & diagnostics', subtitle: 'Android controls the system-level VPN safeguards.'),
        _SettingsPanel(title: 'ANDROID VPN PROTECTION', icon: Icons.shield_outlined, child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text('Always-on VPN and blocking connections without VPN are managed by Android, not by the app.', style: TextStyle(color: OneVpnColors.textSecondary, fontSize: 12, height: 1.5)),
          const SizedBox(height: 12),
          SizedBox(width: double.infinity, child: OutlinedButton.icon(
            onPressed: widget.controller.openSystemVpnSettings,
            style: OutlinedButton.styleFrom(foregroundColor: OneVpnColors.cyan, side: const BorderSide(color: OneVpnColors.border), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12))),
            icon: const Icon(Icons.open_in_new_rounded, size: 17), label: const Text('OPEN ANDROID VPN SETTINGS'),
          )),
        ])),
        const SizedBox(height: 13),
        AnimatedBuilder(animation: widget.controller, builder: (context, _) {
          final logs = widget.controller.logs;
          return _SettingsPanel(title: 'CONNECTION DIAGNOSTICS', icon: Icons.monitor_heart_outlined, trailing: Text('${logs.length} EVENTS', style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w900)), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              Expanded(child: _Diagnostic(label: 'VPN STATE', value: widget.controller.stageLabel)),
              const SizedBox(width: 8),
              Expanded(child: _Diagnostic(label: 'ENDPOINTS', value: '${widget.controller.servers.length} available')),
            ]),
            const SizedBox(height: 12),
            Container(height: 180, width: double.infinity, padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(color: OneVpnColors.canvas, borderRadius: BorderRadius.circular(12), border: Border.all(color: OneVpnColors.border)),
              child: logs.isEmpty ? const Center(child: Text('Engine logs will appear here when available.', style: TextStyle(color: OneVpnColors.textMuted, fontSize: 11)))
                : SingleChildScrollView(reverse: true, child: SelectableText(logs.join('\n'), style: const TextStyle(fontFamily: 'monospace', fontSize: 10, color: OneVpnColors.textSecondary, height: 1.5))),
            ),
            const SizedBox(height: 8),
            Align(alignment: Alignment.centerRight, child: TextButton.icon(
              onPressed: logs.isEmpty ? null : () {
                Clipboard.setData(ClipboardData(text: logs.join('\n')));
                ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Diagnostic log copied.')));
              },
              icon: const Icon(Icons.copy_rounded, size: 15), label: const Text('COPY LOGS'),
            )),
          ]));
        }),
        const SizedBox(height: 22),
        const Center(child: Column(children: [
          Text('onevpn', style: TextStyle(color: OneVpnColors.textPrimary, fontSize: 17, fontWeight: FontWeight.w900, letterSpacing: -0.5)),
          SizedBox(height: 4),
          Text('OPENVPN CLIENT  ·  VERSION 1.0.0', style: TextStyle(color: OneVpnColors.textMuted, fontSize: 9, fontWeight: FontWeight.w800, letterSpacing: 1)),
        ])),
      ],
    ),
  );
}

class _SectionIntro extends StatelessWidget {
  final String title; final String subtitle;
  const _SectionIntro({required this.title, required this.subtitle});
  @override
  Widget build(BuildContext context) => Padding(padding: const EdgeInsets.only(bottom: 13), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
    Text(title, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 19, fontWeight: FontWeight.w800, letterSpacing: -0.5)),
    const SizedBox(height: 4), Text(subtitle, style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 12, height: 1.45)),
  ]));
}
class _SettingsPanel extends StatelessWidget {
  final String title; final IconData icon; final Widget child; final Widget? trailing;
  const _SettingsPanel({required this.title, required this.icon, required this.child, this.trailing});
  @override
  Widget build(BuildContext context) => Container(padding: const EdgeInsets.all(15),
    decoration: BoxDecoration(color: OneVpnColors.surface, borderRadius: BorderRadius.circular(17), border: Border.all(color: OneVpnColors.border)),
    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Row(children: [Icon(icon, color: OneVpnColors.cyan, size: 17), const SizedBox(width: 8), Expanded(child: Text(title, style: const TextStyle(color: OneVpnColors.textSecondary, fontSize: 9, fontWeight: FontWeight.w900, letterSpacing: 1))), if (trailing != null) trailing!]),
      const SizedBox(height: 14), child,
    ]),
  );
}
class _Field extends StatelessWidget {
  final TextEditingController controller; final String label; final IconData icon;
  const _Field({required this.controller, required this.label, required this.icon});
  @override
  Widget build(BuildContext context) => TextField(controller: controller, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 13), decoration: InputDecoration(labelText: label, prefixIcon: Icon(icon, size: 18)));
}
class _Diagnostic extends StatelessWidget {
  final String label; final String value;
  const _Diagnostic({required this.label, required this.value});
  @override
  Widget build(BuildContext context) => Container(padding: const EdgeInsets.all(11), decoration: BoxDecoration(color: OneVpnColors.canvas, borderRadius: BorderRadius.circular(11)), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
    Text(label, style: const TextStyle(color: OneVpnColors.textMuted, fontSize: 8, fontWeight: FontWeight.w900, letterSpacing: 0.8)),
    const SizedBox(height: 4), Text(value, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: OneVpnColors.textPrimary, fontSize: 11, fontWeight: FontWeight.w800)),
  ]));
}
