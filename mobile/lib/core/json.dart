/// Strict readers for server JSON. A missing or wrong-typed field throws
/// [FormatException] instead of silently becoming 0 or "".

int jsonInt(Map<String, dynamic> j, String key) {
  final v = j[key];
  if (v is num) return v.toInt();
  throw FormatException('Missing or invalid "$key"');
}

String jsonStr(Map<String, dynamic> j, String key) {
  final v = j[key];
  if (v is String) return v;
  throw FormatException('Missing or invalid "$key"');
}

String? jsonStrOrNull(Map<String, dynamic> j, String key) {
  final v = j[key];
  return v is String ? v : null;
}
