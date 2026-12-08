import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:apartment_ledger/core/api_config.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => SharedPreferences.setMockInitialValues({}));

  test('defaults to the emulator host address', () async {
    expect(await ApiConfig().baseUrl(), ApiConfig.defaultUrl);
  });

  test('a saved override wins, and clearing restores the default', () async {
    final config = ApiConfig();
    await config.setOverride('http://192.168.1.5:8080/api/v1');
    expect(await config.baseUrl(), 'http://192.168.1.5:8080/api/v1');
    await config.setOverride('');
    expect(await config.baseUrl(), ApiConfig.defaultUrl);
  });

  test('normalize drops a trailing slash and adds /api/v1 to a bare host', () {
    expect(ApiConfig.normalize('http://192.168.1.5:8080/'), 'http://192.168.1.5:8080/api/v1');
    expect(ApiConfig.normalize(' https://api.example.com/api/v1/ '), 'https://api.example.com/api/v1');
  });

  test('rejects addresses that are not http or https', () {
    expect(() => ApiConfig.normalize('192.168.1.5:8080'), throwsArgumentError);
    expect(() => ApiConfig.normalize('ftp://x.com'), throwsArgumentError);
    expect(() => ApiConfig.normalize(''), throwsArgumentError);
  });
}
