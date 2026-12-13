import 'package:shared_preferences/shared_preferences.dart';

/// Where the app finds the backend.
///
/// A build made with `--dart-define=API_BASE_URL=...` always talks to that
/// address: a saved override is ignored, so nobody can talk a resident into
/// pointing a release build at another server. Only a build without
/// API_BASE_URL (a developer build) uses the address typed on the login screen,
/// falling back to the Android emulator's address for a backend on the host.
class ApiConfig {
  ApiConfig({String fromBuild = _buildUrl}) : _fromBuild = fromBuild;

  static const _prefKey = 'api_base_url';
  static const _buildUrl = String.fromEnvironment('API_BASE_URL');
  static const defaultUrl = 'http://10.0.2.2:8080/api/v1';

  final String _fromBuild;

  /// Whether the login screen may offer the server-address dialog: only when
  /// no address was fixed at build time. (A debug build with API_BASE_URL
  /// ignores the override too, so the dialog would do nothing there.)
  bool get allowsOverride => _fromBuild.isEmpty;

  Future<String> baseUrl() async {
    if (_fromBuild.isNotEmpty) return normalize(_fromBuild);
    final prefs = await SharedPreferences.getInstance();
    final saved = prefs.getString(_prefKey);
    if (saved != null && saved.isNotEmpty) return saved;
    return defaultUrl;
  }

  /// Saves an address typed by the user. Null or empty clears it.
  /// Throws [ArgumentError] when the text is not an http(s) address.
  Future<void> setOverride(String? url) async {
    final prefs = await SharedPreferences.getInstance();
    if (url == null || url.trim().isEmpty) {
      await prefs.remove(_prefKey);
      return;
    }
    await prefs.setString(_prefKey, normalize(url));
  }

  /// Trims, drops a trailing slash, and appends /api/v1 when only a host was given.
  static String normalize(String input) {
    final text = input.trim();
    final uri = Uri.tryParse(text);
    final ok = uri != null && (uri.scheme == 'http' || uri.scheme == 'https') && uri.host.isNotEmpty;
    if (!ok) {
      throw ArgumentError('Enter a full address such as http://192.168.1.5:8080');
    }
    var result = text.endsWith('/') ? text.substring(0, text.length - 1) : text;
    if (uri.path.isEmpty || uri.path == '/') result = '$result/api/v1';
    return result;
  }
}
