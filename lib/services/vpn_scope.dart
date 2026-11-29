import 'package:flutter/widgets.dart';
import 'vpn_controller.dart';

/// Makes the single [VpnController] available to every screen and rebuilds
/// dependents whenever it (or its settings) notifies.
class VpnScope extends InheritedNotifier<VpnController> {
  const VpnScope({
    super.key,
    required VpnController controller,
    required super.child,
  }) : super(notifier: controller);

  /// Reads the controller without subscribing (safe in initState / callbacks).
  static VpnController read(BuildContext context) {
    final scope = context.getInheritedWidgetOfExactType<VpnScope>();
    assert(scope != null, 'VpnScope not found in widget tree');
    return scope!.notifier!;
  }

  static VpnController of(BuildContext context) {
    final scope = context.dependOnInheritedWidgetOfExactType<VpnScope>();
    assert(scope != null, 'VpnScope not found in widget tree');
    return scope!.notifier!;
  }
}
