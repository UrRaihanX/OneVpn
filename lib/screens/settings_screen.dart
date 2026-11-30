import 'package:flutter/material.dart';

import '../services/ovpn_tuning.dart';
import '../services/vpn_controller.dart';
import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import '../widgets/ov_widgets.dart';
import 'about_screen.dart';

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  final _ownerCtrl = TextEditingController();
  final _repoCtrl = TextEditingController();
  final _branchCtrl = TextEditingController();
  final _userCtrl = TextEditingController();
  final _passCtrl = TextEditingController();
  final _dnsCtrl = TextEditingController();

  bool _loaded = false;
  bool _saving = false;
  bool _showPass = false;
  String? _dnsError;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _load());
  }

  Future<void> _load() async {
    final c = VpnScope.read(context);
    final repo = await c.serverService.getRepoConfig();
    final creds = await c.getSavedCredentials();
    if (!mounted) return;
    _ownerCtrl.text = repo.owner;
    _repoCtrl.text = repo.repo;
    _branchCtrl.text = repo.branch;
    _userCtrl.text = creds.username;
    _passCtrl.text = creds.password;
    _dnsCtrl.text = c.settings.customDns;
    setState(() => _loaded = true);
  }

  @override
  void dispose() {
    _ownerCtrl.dispose();
    _repoCtrl.dispose();
    _branchCtrl.dispose();
    _userCtrl.dispose();
    _passCtrl.dispose();
    _dnsCtrl.dispose();
    super.dispose();
  }

  void _toast(String msg) {
    if (!mounted) return;
    final m = ScaffoldMessenger.of(context);
    m.hideCurrentSnackBar();
    m.showSnackBar(SnackBar(content: Text(msg)));
  }

  Future<void> _saveSource(VpnController c) async {
    setState(() => _saving = true);
    try {
      await c.serverService.saveRepoConfig(
        _ownerCtrl.text,
        _repoCtrl.text,
        branch: _branchCtrl.text,
      );
    } on FormatException catch (e) {
      if (mounted) setState(() => _saving = false);
      _toast(e.message);
      return;
    }
    try {
      await c.saveCredentials(_userCtrl.text, _passCtrl.text);
      await c.syncServers(force: true);
      _toast('Saved. Servers synced.');
    } catch (_) {
      _toast('Could not save everything. Try again.');
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _applyCustomDns(VpnController c) async {
    final raw = _dnsCtrl.text.trim();
    if (!OvpnTuning.isValidDnsList(raw)) {
      setState(() => _dnsError = 'Enter valid IP addresses, e.g. 1.1.1.1, 8.8.8.8');
      return;
    }
    setState(() => _dnsError = null);
    await c.settings.setCustomDns(raw);
    FocusManager.instance.primaryFocus?.unfocus();
    _toast(c.isConnected
        ? 'DNS saved. Reconnect to apply it.'
        : 'DNS saved. Applied on next connect.');
  }

  @override
  Widget build(BuildContext context) {
    final c = VpnScope.of(context);
    final t = context.ov;
    final s = c.settings;

    if (!_loaded) {
      return const Center(child: CircularProgressIndicator());
    }

    return ListView(
      padding: const EdgeInsets.only(bottom: OvSpace.xxl),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      children: [
        const PageHeader(title: 'Settings'),

        // ---- connection ------------------------------------------------------
        const SectionLabel('Connection'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              OvSwitchRow(
                title: 'Auto-connect on launch',
                subtitle: 'Connect to your selected server when OneVPN opens.',
                value: s.autoConnect,
                onChanged: s.setAutoConnect,
              ),
              OvSwitchRow(
                title: 'Auto-reconnect',
                subtitle:
                    'If the tunnel drops while the app is open, retry up to 3 times. Disconnecting yourself never retries.',
                value: s.autoReconnect,
                onChanged: s.setAutoReconnect,
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  OvSpace.gutter,
                  OvSpace.lg,
                  OvSpace.gutter,
                  OvSpace.lg,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('Preferred protocol',
                        style: OvText.sans(t.text, size: 15, weight: FontWeight.w500)),
                    const SizedBox(height: 2),
                    Text(
                      'Used by "Connect to fastest" and as the default server filter. '
                      'Each server file defines its own protocol, so this does not rewrite profiles.',
                      style: OvText.sans(t.textDim, size: 12.5),
                    ),
                    const SizedBox(height: OvSpace.md),
                    OvSegmented<String>(
                      value: s.preferredProtocol,
                      onChanged: s.setPreferredProtocol,
                      options: const [
                        (value: 'AUTO', label: 'AUTO'),
                        (value: 'UDP', label: 'UDP'),
                        (value: 'TCP', label: 'TCP'),
                      ],
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),

        // ---- privacy & DNS ---------------------------------------------------
        const SectionLabel('Privacy and DNS'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              OvSwitchRow(
                title: 'Show public IP',
                subtitle:
                    'Looks up your address with api.ipify.org. Turn off to make no lookup requests.',
                value: s.showPublicIp,
                onChanged: (v) async {
                  await s.setShowPublicIp(v);
                  if (v) await c.refreshPublicIp();
                },
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  OvSpace.gutter,
                  OvSpace.lg,
                  OvSpace.gutter,
                  OvSpace.lg,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('DNS resolver',
                        style: OvText.sans(t.text, size: 15, weight: FontWeight.w500)),
                    const SizedBox(height: 2),
                    Text(
                      'Adds your chosen resolvers to the profile at connect time. '
                      'This sets which DNS the tunnel is asked to use. Run a leak test '
                      'on a site you trust to confirm the result.',
                      style: OvText.sans(t.textDim, size: 12.5),
                    ),
                    const SizedBox(height: OvSpace.md),
                    Wrap(
                      spacing: OvSpace.sm,
                      runSpacing: OvSpace.sm,
                      children: [
                        for (final o in const [
                          ('off', 'Server default'),
                          ('cloudflare', 'Cloudflare'),
                          ('google', 'Google'),
                          ('quad9', 'Quad9'),
                          ('custom', 'Custom'),
                        ])
                          ChoiceChip(
                            label: Text(o.$2),
                            selected: s.dnsPreset == o.$1,
                            onSelected: (_) => s.setDnsPreset(o.$1),
                            showCheckmark: false,
                            labelStyle: OvText.mono(
                              s.dnsPreset == o.$1 ? t.onSignal : t.text,
                              size: 12,
                              weight: FontWeight.w600,
                            ),
                            selectedColor: t.signal,
                            backgroundColor: t.surface,
                            side: BorderSide(
                                color: s.dnsPreset == o.$1 ? t.signal : t.line),
                            shape: RoundedRectangleBorder(borderRadius: OvRadius.smAll),
                            materialTapTargetSize: MaterialTapTargetSize.padded,
                          ),
                      ],
                    ),
                    if (OvpnTuning.dnsPresets.containsKey(s.dnsPreset)) ...[
                      const SizedBox(height: OvSpace.md),
                      Text(
                        OvpnTuning.dnsPresets[s.dnsPreset]!.join('  ·  '),
                        style: OvText.mono(t.textDim, size: 12),
                      ),
                    ],
                    if (s.dnsPreset == 'custom') ...[
                      const SizedBox(height: OvSpace.md),
                      TextField(
                        controller: _dnsCtrl,
                        keyboardType: TextInputType.text,
                        autocorrect: false,
                        enableSuggestions: false,
                        style: OvText.mono(t.text, size: 14),
                        onSubmitted: (_) => _applyCustomDns(c),
                        decoration: InputDecoration(
                          labelText: 'DNS servers (comma separated)',
                          hintText: '1.1.1.1, 8.8.8.8',
                          errorText: _dnsError,
                        ),
                      ),
                      const SizedBox(height: OvSpace.md),
                      OvButton(
                        label: 'SAVE DNS',
                        primary: false,
                        onPressed: () => _applyCustomDns(c),
                      ),
                    ],
                  ],
                ),
              ),
              OvNavRow(
                icon: Icons.shield_outlined,
                title: 'Kill switch',
                subtitle:
                    'Android Always-on VPN with "Block connections without VPN".',
                onTap: c.openSystemVpnSettings,
              ),
            ],
          ),
        ),

        // ---- appearance ------------------------------------------------------
        const SectionLabel('Appearance'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.lg,
            OvSpace.gutter,
            OvSpace.lg,
          ),
          child: OvSegmented<ThemeMode>(
            value: s.themeMode,
            onChanged: s.setThemeMode,
            options: const [
              (value: ThemeMode.dark, label: 'DARK'),
              (value: ThemeMode.light, label: 'LIGHT'),
              (value: ThemeMode.system, label: 'SYSTEM'),
            ],
          ),
        ),

        // ---- server source ---------------------------------------------------
        const SectionLabel('Server source'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.lg,
            OvSpace.gutter,
            0,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'OneVPN adds, updates and removes servers whenever .ovpn files change in this GitHub repository.',
                style: OvText.sans(t.textDim, size: 12.5),
              ),
              const SizedBox(height: OvSpace.md),
              TextField(
                controller: _ownerCtrl,
                autocorrect: false,
                decoration: const InputDecoration(labelText: 'GitHub owner'),
              ),
              const SizedBox(height: OvSpace.md),
              TextField(
                controller: _repoCtrl,
                autocorrect: false,
                decoration: const InputDecoration(labelText: 'Repository'),
              ),
              const SizedBox(height: OvSpace.md),
              TextField(
                controller: _branchCtrl,
                autocorrect: false,
                decoration: const InputDecoration(labelText: 'Branch (default: data)'),
              ),
              const SizedBox(height: OvSpace.xl),
              Text('OpenVPN login (optional)',
                  style: OvText.sans(t.text, size: 15, weight: FontWeight.w500)),
              const SizedBox(height: 2),
              Text(
                'Leave blank for certificate-only or public servers. Stored in the Android Keystore.',
                style: OvText.sans(t.textDim, size: 12.5),
              ),
              const SizedBox(height: OvSpace.md),
              TextField(
                controller: _userCtrl,
                autocorrect: false,
                enableSuggestions: false,
                decoration: const InputDecoration(labelText: 'Username'),
              ),
              const SizedBox(height: OvSpace.md),
              TextField(
                controller: _passCtrl,
                obscureText: !_showPass,
                autocorrect: false,
                enableSuggestions: false,
                decoration: InputDecoration(
                  labelText: 'Password',
                  suffixIcon: IconButton(
                    tooltip: _showPass ? 'Hide password' : 'Show password',
                    icon: Icon(
                      _showPass
                          ? Icons.visibility_off_outlined
                          : Icons.visibility_outlined,
                      color: t.textDim,
                    ),
                    onPressed: () => setState(() => _showPass = !_showPass),
                  ),
                ),
              ),
              const SizedBox(height: OvSpace.lg),
              OvButton(
                label: 'SAVE AND SYNC',
                icon: Icons.save_rounded,
                loading: _saving,
                onPressed: () => _saveSource(c),
              ),
            ],
          ),
        ),

        // ---- about -----------------------------------------------------------
        const SectionLabel('About'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              OvNavRow(
                icon: Icons.info_outline_rounded,
                title: 'About and help',
                subtitle: 'Version, how it works, troubleshooting',
                onTap: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(builder: (_) => const AboutScreen()),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
