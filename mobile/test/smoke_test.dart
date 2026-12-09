import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:apartment_ledger/app.dart';
import 'package:apartment_ledger/core/providers.dart';
import 'package:apartment_ledger/core/version_check.dart';

import 'helpers/fake_adapter.dart';

void main() {
  testWidgets('a signed-out user lands on the login screen', (tester) async {
    SharedPreferences.setMockInitialValues({});
    await tester.pumpWidget(ProviderScope(
      overrides: [
        tokenStoreProvider.overrideWithValue(MemoryTokenStore()),
        versionCheckProvider.overrideWith((ref) async => VersionCheck.ok),
      ],
      child: const App(),
    ));
    await tester.pumpAndSettle();
    expect(find.text('Sign in to your society'), findsOneWidget);
    expect(find.text('Password'), findsWidgets);
  });
}
