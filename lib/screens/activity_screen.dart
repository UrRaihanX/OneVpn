import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../services/vpn_controller.dart';
import '../services/vpn_scope.dart';
import '../theme/app_theme.dart';
import '../utils/format.dart';
import '../widgets/ov_widgets.dart';

class ActivityScreen extends StatelessWidget {
  const ActivityScreen({super.key});

  void _toast(BuildContext context, String msg) {
    final m = ScaffoldMessenger.of(context);
    m.hideCurrentSnackBar();
    m.showSnackBar(SnackBar(content: Text(msg)));
  }

  Future<void> _confirmReset(BuildContext context, VpnController c) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Reset data usage?'),
        content: const Text(
          'This clears the lifetime counters stored on this device. '
          'It does not affect your connection.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('Reset'),
          ),
        ],
      ),
    );
    if (ok == true) await c.settings.resetUsage();
  }

  String _dnsLabel(VpnController c) {
    final servers = c.settings.effectiveDnsServers;
    if (servers.isEmpty) {
      return c.settings.dnsPreset == 'custom' ? 'invalid list' : 'server default';
    }
    return servers.join(', ');
  }

  @override
  Widget build(BuildContext context) {
    final c = VpnScope.of(context);
    final t = context.ov;
    final st = c.status;
    final connected = c.isConnected;
    final s = c.settings;
    final server = c.selectedServer;

    return ListView(
      padding: const EdgeInsets.only(bottom: OvSpace.xl),
      children: [
        const PageHeader(
          title: 'Activity',
          subtitle: 'Traffic, security status and diagnostics',
        ),

        // ---- live throughput -------------------------------------------------
        const SectionLabel('Throughput'),
        Container(
          decoration: BoxDecoration(
            border: Border.symmetric(horizontal: BorderSide(color: t.line)),
          ),
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.md,
            OvSpace.gutter,
            OvSpace.md,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(
                height: 84,
                width: double.infinity,
                child: connected && c.speedInHistory.length > 1
                    ? Semantics(
                        label:
                            'Throughput chart. Download ${Fmt.speed(st?.speedIn)}, upload ${Fmt.speed(st?.speedOut)}.',
                        child: ExcludeSemantics(
                          child: CustomPaint(
                            painter: _SparkPainter(
                              down: c.speedInHistory,
                              up: c.speedOutHistory,
                              downColor: t.signal,
                              upColor: t.caution,
                              grid: t.line,
                            ),
                          ),
                        ),
                      )
                    : Center(
                        child: Text(
                          connected ? 'Collecting samples…' : 'Connect to see live throughput',
                          style: OvText.mono(t.textFaint, size: 12),
                        ),
                      ),
              ),
              const SizedBox(height: OvSpace.sm),
              Row(
                children: [
                  _Legend(color: t.signal, label: 'DOWN ${connected ? Fmt.speed(st?.speedIn) : '—'}'),
                  const SizedBox(width: OvSpace.xl),
                  _Legend(color: t.caution, label: 'UP ${connected ? Fmt.speed(st?.speedOut) : '—'}'),
                ],
              ),
            ],
          ),
        ),

        // ---- this session ----------------------------------------------------
        const SectionLabel('This session'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              ReadoutRow(label: 'Duration', value: connected ? (st?.duration ?? '00:00:00') : '—'),
              ReadoutRow(label: 'Received', value: connected ? Fmt.bytesFromString(st?.byteIn) : '—'),
              ReadoutRow(label: 'Sent', value: connected ? Fmt.bytesFromString(st?.byteOut) : '—'),
            ],
          ),
        ),

        // ---- lifetime usage --------------------------------------------------
        SectionLabel(
          'Data usage',
          trailing: TextButton(
            onPressed: (s.usageIn + s.usageOut) == 0 ? null : () => _confirmReset(context, c),
            style: TextButton.styleFrom(
              minimumSize: const Size(OvSpace.touch, 40),
              foregroundColor: t.textDim,
            ),
            child: Text('RESET',
                style: OvText.mono(t.textDim, size: 11, weight: FontWeight.w700, spacing: 1)),
          ),
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.xl,
            OvSpace.sm,
            0,
          ),
        ),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              ReadoutRow(label: 'Received', value: Fmt.bytes(s.usageIn)),
              ReadoutRow(label: 'Sent', value: Fmt.bytes(s.usageOut)),
              ReadoutRow(
                label: 'Total',
                value: Fmt.bytes(s.usageIn + s.usageOut),
                valueColor: t.signal,
              ),
              ReadoutRow(
                label: 'Since',
                value: s.usageSince == null ? 'first connection' : Fmt.date(s.usageSince!),
              ),
            ],
          ),
        ),

        // ---- security status -------------------------------------------------
        const SectionLabel('Security status'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              ReadoutRow(
                label: 'Tunnel',
                value: connected ? 'ACTIVE' : (c.isConnecting ? 'STARTING' : 'INACTIVE'),
                valueColor: connected ? t.signal : (c.isConnecting ? t.caution : t.textDim),
              ),
              ReadoutRow(label: 'Protocol', value: server?.protocol ?? '—'),
              ReadoutRow(label: 'Extra DNS', value: _dnsLabel(c)),
              ReadoutRow(
                label: 'Kill switch',
                value: 'Android setting',
                trailing: Icon(Icons.chevron_right_rounded, color: t.textFaint),
                onTap: c.openSystemVpnSettings,
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.sm,
            OvSpace.gutter,
            0,
          ),
          child: Text(
            'Android does not tell apps whether Always-on VPN and "Block connections without VPN" are enabled, so OneVPN cannot show that state. Open the system page to check it.',
            style: OvText.sans(t.textFaint, size: 12),
          ),
        ),

        // ---- diagnostics -----------------------------------------------------
        const SectionLabel('Diagnostics'),
        Container(
          decoration: BoxDecoration(border: Border(top: BorderSide(color: t.line))),
          child: Column(
            children: [
              ReadoutRow(label: 'Endpoint', value: c.diagEndpoint ?? '—'),
              ReadoutRow(
                label: 'Reachability',
                value: c.diagAt == null
                    ? '—'
                    : (c.diagPingMs == null ? 'no response' : '${c.diagPingMs} ms'),
                valueColor: c.diagAt != null && c.diagPingMs == null ? t.alert : null,
              ),
              ReadoutRow(
                label: connected ? 'Tunnel IP' : 'Your IP',
                value: c.publicIp ?? '—',
              ),
              ReadoutRow(
                label: 'Checked',
                value: c.diagAt == null ? 'never' : Fmt.clock(c.diagAt!),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.lg,
            OvSpace.gutter,
            0,
          ),
          child: Row(
            children: [
              Expanded(
                child: OvButton(
                  label: 'RUN CHECK',
                  icon: Icons.network_check_rounded,
                  loading: c.diagRunning,
                  onPressed: server == null ? null : c.runDiagnostics,
                ),
              ),
              const SizedBox(width: OvSpace.md),
              Expanded(
                child: OvButton(
                  label: 'COPY REPORT',
                  icon: Icons.copy_rounded,
                  primary: false,
                  onPressed: () async {
                    await Clipboard.setData(
                      ClipboardData(text: c.buildDiagnosticsReport()),
                    );
                    if (context.mounted) _toast(context, 'Report copied. It has no credentials.');
                  },
                ),
              ),
            ],
          ),
        ),
        if (connected)
          Padding(
            padding: const EdgeInsets.fromLTRB(
              OvSpace.gutter,
              OvSpace.sm,
              OvSpace.gutter,
              0,
            ),
            child: Text(
              'While connected, the reachability probe travels through the tunnel.',
              style: OvText.sans(t.textFaint, size: 12),
            ),
          ),

        // ---- engine log ------------------------------------------------------
        SectionLabel(
          'Engine log (${c.logs.length})',
          trailing: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              OvIconButton(
                icon: Icons.copy_rounded,
                tooltip: 'Copy log',
                onPressed: c.logs.isEmpty
                    ? null
                    : () async {
                        await Clipboard.setData(ClipboardData(text: c.logs.join('\n')));
                        if (context.mounted) _toast(context, 'Log copied');
                      },
              ),
              OvIconButton(
                icon: Icons.delete_outline_rounded,
                tooltip: 'Clear log',
                onPressed: c.logs.isEmpty ? null : c.clearLogs,
              ),
            ],
          ),
          padding: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.xl,
            OvSpace.sm,
            0,
          ),
        ),
        Container(
          height: 220,
          margin: const EdgeInsets.fromLTRB(
            OvSpace.gutter,
            OvSpace.sm,
            OvSpace.gutter,
            0,
          ),
          padding: const EdgeInsets.all(OvSpace.md),
          decoration: BoxDecoration(
            color: t.surface,
            borderRadius: OvRadius.smAll,
            border: Border.all(color: t.line),
          ),
          child: c.logs.isEmpty
              ? Center(
                  child: Text('No engine output yet',
                      style: OvText.mono(t.textFaint, size: 12)),
                )
              : SingleChildScrollView(
                  reverse: true,
                  child: SelectableText(
                    c.logs.join('\n'),
                    style: OvText.mono(t.textDim, size: 11, height: 1.5),
                  ),
                ),
        ),
      ],
    );
  }
}

class _Legend extends StatelessWidget {
  final Color color;
  final String label;
  const _Legend({required this.color, required this.label});

  @override
  Widget build(BuildContext context) {
    final t = context.ov;
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(width: 10, height: 3, color: color),
        const SizedBox(width: OvSpace.sm),
        Text(label, style: OvText.mono(t.textDim, size: 11.5, weight: FontWeight.w500)),
      ],
    );
  }
}

class _SparkPainter extends CustomPainter {
  final List<int> down;
  final List<int> up;
  final Color downColor;
  final Color upColor;
  final Color grid;

  _SparkPainter({
    required this.down,
    required this.up,
    required this.downColor,
    required this.upColor,
    required this.grid,
  });

  @override
  void paint(Canvas canvas, Size size) {
    // Baseline + midline.
    final g = Paint()
      ..color = grid
      ..strokeWidth = 1;
    canvas.drawLine(Offset(0, size.height - 0.5), Offset(size.width, size.height - 0.5), g);
    canvas.drawLine(Offset(0, size.height / 2), Offset(size.width, size.height / 2), g);

    var maxV = 1;
    for (final v in down) {
      if (v > maxV) maxV = v;
    }
    for (final v in up) {
      if (v > maxV) maxV = v;
    }

    void line(List<int> data, Color color) {
      if (data.length < 2) return;
      final path = Path();
      for (var i = 0; i < data.length; i++) {
        final x = size.width * i / (data.length - 1);
        final y = size.height - (data[i] / maxV) * (size.height - 4) - 2;
        if (i == 0) {
          path.moveTo(x, y);
        } else {
          path.lineTo(x, y);
        }
      }
      canvas.drawPath(
        path,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2
          ..strokeJoin = StrokeJoin.round
          ..color = color,
      );
    }

    line(down, downColor);
    line(up, upColor);
  }

  @override
  bool shouldRepaint(_SparkPainter old) => true;
}
