/// Small formatting helpers shared by screens.
class Fmt {
  static String bytes(num raw) {
    final bytes = raw.toInt();
    if (bytes <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    double val = bytes.toDouble();
    int unit = 0;
    while (val >= 1024 && unit < units.length - 1) {
      val /= 1024;
      unit++;
    }
    return '${val.toStringAsFixed(unit == 0 ? 0 : (val >= 100 ? 0 : 1))} ${units[unit]}';
  }

  static String bytesFromString(String? raw) =>
      bytes(int.tryParse(raw ?? '') ?? 0);

  static String speed(int? bps) {
    if (bps == null || bps <= 0) return '0 B/s';
    return '${bytes(bps)}/s';
  }

  static String clock(DateTime dt) {
    final h = dt.hour.toString().padLeft(2, '0');
    final m = dt.minute.toString().padLeft(2, '0');
    return '$h:$m';
  }

  static String date(DateTime dt) {
    const months = [
      'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
      'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
    ];
    return '${months[dt.month - 1]} ${dt.day}';
  }
}
