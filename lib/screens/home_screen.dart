import 'dart:math' as math;
import 'package:flutter/material.dart';

import '../models/vpn_server.dart';
import '../services/vpn_controller.dart';
import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import '../utils/format.dart';
import '../widgets/connect_dial.dart';
import '../widgets/ov_widgets.dart';

class HomeScreen extends StatelessWidget {
  final VoidCallback onOpenServers;
  final VoidCallback onOpenActivity;
  final VoidCallback onOpenSettings;

  const HomeScreen({
    super.key,
    required this.onOpenServers,
    required this.onOpenActivity,
    required this.onOpenSettings,
  });

  DialPhase _phase(VpnController c) {
    if (c.isConnected) return DialPhase.connected;
    if (c.isConnecting) return DialPhase.connecting;
    if (c.hasFailed) return DialPhase.failed;
    return DialPhase.idle;
  }

  Color _statusColor(OvTokens t, DialPhase p) {
    switch (p) {
      case DialPhase.connected:
        return t.signal;
      case DialPhase.connecting:
        return t.caution;
      case DialPhase.failed:
        return t.alert;
      case DialPhase.idle:
        return t.text;
    }
  }

  String _dialLabel(VpnController c, DialPhase p) {
    switch (p) {
      case DialPhase.connected:
        return 'Connected. Double tap to disconnect.';
      case DialPhase.connecting:
        return 'Connecting. Double tap to cancel.';
      case DialPhase.failed:
        return 'Connection failed. Double tap to try again.';
      case DialPhase.idle:
        return 'Disconnected. Double tap to connect.';
    }
  }

  @override
  Widget build(BuildContext context) {
    final c = VpnScope.of(context);
    final t = context.ov;
    final phase = _phase(c);
    final width = MediaQuery.of(context).size.width;
    final dialSize = math.min(236.0, width - 96);
    final selected = c.selectedServer;
    final status = c.status;

    return ListView(
      padding: const EdgeInsets.only(bottom: OvSpace.xl),
      children: [
        _TopBar(controller: c),
        _Notices(
          controller: c,
          onOpenSettings: onOpenSettings,
          onOpenActivity: onOpenActivity,
        ),
        const SizedBox(height: OvSpace.lg),
        Center(
          child: ConnectDial(
            size: dialSize,
            phase: phase,
            semanticLabel: _dialLabel(c, phase),
            onTap: c.toggleConnection,
          ),
        ),
        const SizedBox(height: OvSpace.lg),
        Semantics(
          liveRegion: true,
          child: Column(
            children: [
              Text(c.statusWord, style: OvText.display(_statusColor(t, phase))),
              const SizedBox(height: OvSpace.sm),
              Text(
                c.stageDetail,
                textAlign: TextAlign.center,
                style: OvText.sans(t.textDim, size: 13.5),
              ),
            ],
          ),
        ),
        const SizedBox(height: OvSpace.md),
        Center(
          child: Text(
            c.isConnected ? (status?.duration ?? '00:00:00') : '--:--:--',
            style: OvText.numeral(c.isConnected ? t.text : t.textFaint),
          ),
        ),
        const SectionLabel('Session'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              _IpRow(controller: c),
              ReadoutRow(
                label: 'Down',
                value: c.isConnected
                    ? '${Fmt.speed(status?.speedIn)}  ·  ${Fmt.bytesFromString(status?.byteIn)}'
                    : '—',
              ),
              ReadoutRow(
                label: 'Up',
                value: c.isConnected
                    ? '${Fmt.speed(status?.speedOut)}  ·  ${Fmt.bytesFromString(status?.byteOut)}'
                    : '—',
              ),
            ],
          ),
        ),
        const SectionLabel('Server'),
        _ServerStrip(server: selected, onTap: onOpenServers, busy: c.isSyncing),
        Padding(
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.lg,
            OvSpace.gutter,
            0,
          ),
          child: OvButton(
            label: c.isPinging ? 'TESTING LATENCY' : 'CONNECT TO FASTEST',
            icon: Icons.bolt_rounded,
            primary: false,
            loading: c.isPinging,
            onPressed: c.servers.isEmpty ? null : c.connectSmartFastest,
          ),
        ),
      ],
    );
  }
}

class _TopBar extends StatelessWidget {
  final VpnController controller;
  const _TopBar({required this.controller});

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final synced = controller.lastSyncedAt;
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        OvSpace.gutter,
        OvSpace.md,
        OvSpace.sm,
        0,
      ),
      child: Row(
        children: [
          ClipRRect(
            borderRadius: OvRadius.smAll,
            child: Image.asset(
              'assets/images/logo.png',
              width: 30,
              height: 30,
              fit: BoxFit.cover,
              excludeFromSemantics: true,
            ),
          ),
          const SizedBox(width: OvSpace.md),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('ONEVPN',
                    style: OvText.mono(t.text,
                        size: 16, weight: FontWeight.w700, spacing: 3)),
                Text(
                  synced == null
                      ? 'Syncing servers…'
                      : '${controller.servers.length} servers · synced ${Fmt.clock(synced)}',
                  style: OvText.mono(t.textFaint, size: 11),
                ),
              ],
            ),
          ),
          OvIconButton(
            icon: Icons.sync_rounded,
            tooltip: 'Sync servers',
            busy: controller.isSyncing,
            onPressed: () => controller.syncServers(force: true),
          ),
        ],
      ),
    );
  }
}

class _Notices extends StatelessWidget {
  final VpnController controller;
  final VoidCallback onOpenSettings;
  final VoidCallback onOpenActivity;

  const _Notices({
    required this.controller,
    required this.onOpenSettings,
    required this.onOpenActivity,
  });

  @override
  Widget build(BuildContext context) {
    final c = controller;

    if (c.hasFailed) {
      final String title;
      final List<NoticeAction> actions;
      switch (c.errorKind) {
        case ErrorKind.timeout:
          title = 'CONNECTION TIMED OUT';
          actions = [
            NoticeAction('Try fastest', c.connectSmartFastest),
            NoticeAction('Retry', c.connect),
            NoticeAction('Dismiss', c.dismissError),
          ];
        case ErrorKind.auth:
          title = 'LOGIN REJECTED';
          actions = [
            NoticeAction('Credentials', onOpenSettings),
            NoticeAction('Dismiss', c.dismissError),
          ];
        case ErrorKind.permission:
          title = 'VPN PERMISSION NEEDED';
          actions = [
            NoticeAction('Allow & connect', () async {
              final ok = await c.requestVpnPermission();
              if (ok) await c.connect();
            }),
            NoticeAction('Dismiss', c.dismissError),
          ];
        case ErrorKind.noServers:
          title = 'NO SERVERS AVAILABLE';
          actions = [
            NoticeAction('Sync now', () => c.syncServers(force: true)),
            NoticeAction('Repository', onOpenSettings),
          ];
        case ErrorKind.none:
        case ErrorKind.other:
          title = 'CONNECTION FAILED';
          actions = [
            NoticeAction('Retry', c.connect),
            NoticeAction('Logs', onOpenActivity),
            NoticeAction('Dismiss', c.dismissError),
          ];
      }
      return Padding(
        padding: const EdgeInsets.only(top: OvSpace.md),
        child: Notice(
          level: NoticeLevel.error,
          title: title,
          body: c.lastError,
          actions: actions,
        ),
      );
    }

    final msg = c.statusMessage;
    if (msg != null && msg.isNotEmpty) {
      return Padding(
        padding: const EdgeInsets.only(top: OvSpace.md),
        child: Notice(
          level: NoticeLevel.warn,
          title: 'SYNC NOTE',
          body: msg,
        ),
      );
    }
    return const SizedBox.shrink();
  }
}

class _IpRow extends StatelessWidget {
  final VpnController controller;
  const _IpRow({required this.controller});

  @override
  Widget build(BuildContext context) {
    final c = controller;
    final t = context.ov;
    final enabled = c.settings.showPublicIp;

    final label = c.isConnected ? 'Tunnel IP' : 'Your IP';
    String value;
    Color? color;
    if (!enabled) {
      value = 'lookup off';
      color = t.textFaint;
    } else if (c.ipLoading) {
      value = 'checking…';
      color = t.textDim;
    } else if (c.publicIp != null && c.publicIpViaTunnel == c.isConnected) {
      value = c.publicIp!;
      color = c.isConnected ? t.signal : t.text;
    } else if (c.ipError != null) {
      value = 'unavailable';
      color = t.textFaint;
    } else {
      value = '—';
      color = t.textFaint;
    }

    return ReadoutRow(
      label: label,
      value: value,
      valueColor: color,
      trailing: enabled
          ? SizedBox(
              width: 40,
              height: 40,
              child: IconButton(
                tooltip: 'Check IP again',
                padding: EdgeInsets.zero,
                onPressed: c.ipLoading ? null : () => c.refreshPublicIp(),
                icon: Icon(Icons.refresh_rounded, size: 18, color: t.textDim),
              ),
            )
          : null,
    );
  }
}

class _ServerStrip extends StatelessWidget {
  final VpnServer? server;
  final VoidCallback onTap;
  final bool busy;

  const _ServerStrip({
    required this.server,
    required this.onTap,
    required this.busy,
  });

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    final s = server;
    return Semantics(
      button: true,
      label: s == null
          ? 'Choose a server'
          : 'Server ${s.country}, ${s.protocol}. Change server.',
      child: InkWell(
        onTap: onTap,
        child: Container(
          constraints: const BoxConstraints(minHeight: 68),
          padding: const EdgeInsets.symmetric(
            horizontal: OvSpace.gutter,
            vertical: OvSpace.md,
          ),
          decoration: BoxDecoration(
            border: Border.symmetric(horizontal: BorderSide(color: t.line)),
          ),
          child: Row(
            children: [
              Monogram(code: s?.countryCode ?? '--', active: s != null),
              const SizedBox(width: OvSpace.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      s?.country ?? (busy ? 'Loading servers…' : 'No server selected'),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: OvText.sans(t.text, size: 16, weight: FontWeight.w600),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      s == null ? 'Open the server list' : '${s.name}  ·  ${s.protocol}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: OvText.mono(t.textDim, size: 12),
                    ),
                  ],
                ),
              ),
              if (s != null) ...[
                SignalBars(pingMs: s.pingMs),
                const SizedBox(width: OvSpace.md),
              ],
              Text('CHANGE',
                  style: OvText.mono(t.signal,
                      size: 11, weight: FontWeight.w700, spacing: 1)),
              Icon(Icons.chevron_right_rounded, color: t.signal, size: 20),
            ],
          ),
        ),
      ),
    );
  }
}
