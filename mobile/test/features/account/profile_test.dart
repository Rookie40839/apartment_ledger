import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/account/profile_repository.dart';
import 'package:apartment_ledger/features/account/profile_screen.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

class _Repo implements ProfileRepository {
  _Repo(this.profile);
  final Profile profile;
  @override
  Future<Profile> me() async => profile;
}

class _Session extends SessionNotifier {
  int logouts = 0;
  @override
  Future<Session?> build() async => const Session(role: AppRole.resident, userType: 'RESIDENT', societyId: 's1', userId: 'u1');
  @override
  Future<void> logout() async => logouts++;
}

const _resident = Profile(
  role: 'RESIDENT',
  fullName: 'Asha Rao',
  email: 'asha@x.com',
  mobile: '9876543210',
  aptCode: 'GV-001',
  flatLabel: 'A-101',
  societyName: 'Green Valley',
);

Future<(_Session, GoRouter)> _open(WidgetTester tester, Profile p, {String home = '/resident'}) async {
  tester.view.physicalSize = const Size(800, 2000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final session = _Session();
  final router = GoRouter(initialLocation: '$home/profile', routes: [
    GoRoute(path: '$home/profile', builder: (_, __) => ProfileScreen(home: home)),
    GoRoute(path: '$home/change-password', builder: (_, __) => const Text('CHANGE PASSWORD SCREEN')),
    GoRoute(path: '$home/delete-account', builder: (_, __) => const Text('DELETE ACCOUNT SCREEN')),
  ]);
  addTearDown(router.dispose);
  await tester.pumpWidget(ProviderScope(
    overrides: [profileRepositoryProvider.overrideWithValue(_Repo(p)), sessionProvider.overrideWith(() => session)],
    child: MaterialApp.router(routerConfig: router),
  ));
  await tester.pumpAndSettle();
  return (session, router);
}

void main() {
  testWidgets('shows who is signed in, with flat and apt code for a resident', (tester) async {
    await _open(tester, _resident);
    expect(find.text('Asha Rao'), findsNWidgets(2), reason: 'the identity card and the Full name field');
    expect(find.text('Resident · Green Valley'), findsOneWidget);
    for (final v in ['asha@x.com', '9876543210', 'A-101', 'GV-001']) {
      expect(find.text(v), findsOneWidget, reason: v);
    }
    expect(find.text('AR'), findsOneWidget, reason: 'initials in the avatar');
  });

  testWidgets('staff see their role and no flat rows', (tester) async {
    await _open(tester, const Profile(role: 'SUPER_ADMIN', fullName: 'Ravi', email: 'r@x.com'), home: '/admin');
    expect(find.text('Super admin'), findsOneWidget);
    expect(find.text('Mobile'), findsNothing);
    expect(find.text('Apt code'), findsNothing);
    expect(find.text('Flat'), findsNothing);
  });

  testWidgets('Change password sits on the page; Delete account opens its screen under the same home', (tester) async {
    await _open(tester, _resident);
    expect(find.widgetWithText(OutlinedButton, 'Update password'), findsOneWidget);

    await tester.tap(find.text('Delete account'));
    await tester.pumpAndSettle();
    expect(find.text('DELETE ACCOUNT SCREEN'), findsOneWidget);
  });

  testWidgets('Log out signs out', (tester) async {
    final (session, _) = await _open(tester, _resident);
    await tester.tap(find.text('Log out'));
    await tester.pumpAndSettle();
    expect(session.logouts, 1);
  });

  test('profile parsing and labels', () {
    final p = Profile.fromJson({'role': 'ACCOUNTANT', 'fullName': ' Meena  K ', 'email': 'm@x.com', 'aptCode': null});
    expect(p.roleLabel, 'Accountant');
    expect(p.initials, 'MK');
    expect(p.aptCode, isNull);
    expect(() => Profile.fromJson({'role': 'ADMIN'}), throwsFormatException);
  });
}
