import 'dart:convert';

/// Reads the user id (the "sub" claim) from a JWT without verifying it.
/// The server verifies tokens; the app only uses this to recognise its own rows.
String? jwtSubject(String token) {
  try {
    final parts = token.split('.');
    if (parts.length != 3) return null;
    final json = utf8.decode(base64Url.decode(base64Url.normalize(parts[1])));
    final sub = (jsonDecode(json) as Map<String, dynamic>)['sub'];
    return sub is String ? sub : null;
  } catch (_) {
    return null;
  }
}
