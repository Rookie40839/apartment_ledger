import 'package:apartment_ledger/core/api_client.dart';
import 'package:apartment_ledger/core/api_config.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/phone_verification.dart';
import 'package:apartment_ledger/features/auth/register/email_verification.dart';
import 'package:apartment_ledger/features/auth/register/gps_capture.dart';
import 'package:apartment_ledger/features/auth/register/invite_screen.dart';
import 'package:apartment_ledger/features/auth/register/registration_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:geolocator/geolocator.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../../helpers/fake_adapter.dart';

const _t = '1b9d6bcd-bbfd-4b2d-9b5d-ab8dfbbd4bed';

class _FakeRepo implements RegistrationRepository {
  _FakeRepo({this.info, this.fail});
  final InviteInfo? info;
  final ApiError? fail;
  final List<String> looked = [];

  @override
  Future<InviteInfo> inviteInfo(String token) async {
    looked.add(token);
    if (fail != null) throw fail!;
    return info!;
  }

  @override
  Future<SocietyRegistered> registerSociety(Map<String, dynamic> body) => throw UnimplementedError();
  final List<Map<String, dynamic>> adminBodies = [];
  @override
  Future<AdminRegistered> registerAdmin(Map<String, dynamic> body) async {
    adminBodies.add(body);
    return AdminRegistered(status: adminStatus);
  }

  String adminStatus = 'ACTIVE';
  @override
  Future<ResidentRegistered> registerResident(Map<String, dynamic> body) => throw UnimplementedError();

  final List<String> codesSentTo = [];
  @override
  Future<void> sendEmailCode(String email) async => codesSentTo.add(email);
  @override
  Future<String> verifyEmailCode(String email, String code) async {
    if (code != '123456') throw const ApiError('Invalid or expired OTP', status: 401);
    return 'proof-for-$email';
  }

  final List<String> inviteCodes = [];
  @override
  Future<void> sendInviteCode(String inviteToken) async => inviteCodes.add(inviteToken);
  @override
  Future<String> verifyInviteCode(String inviteToken, String code) async => 'proof-for-invite';
}

class _FakeLocation implements LocationSource {
  _FakeLocation({this.point, this.problem});
  final GeoPoint? point;
  final GpsProblem? problem;
  int appSettings = 0;

  @override
  Future<GeoPoint> current() async {
    if (problem != null) throw GpsUnavailable(problem!);
    return point!;
  }

  @override
  Future<void> openAppSettings() async => appSettings++;
  @override
  Future<void> openLocationSettings() async {}
}

Widget _app(Widget child, {RegistrationRepository? repo, LocationSource? location}) => ProviderScope(
      overrides: [
        smsVerificationRequiredProvider.overrideWith((ref) async => false),
        if (repo != null) registrationRepositoryProvider.overrideWithValue(repo),
        if (location != null) locationSourceProvider.overrideWithValue(location),
      ],
      child: MaterialApp(home: child),
    );

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() => SharedPreferences.setMockInitialValues({}));

  group('DioRegistrationRepository', () {
    ApiClient client(FakeAdapter a) =>
        ApiClient(tokenStore: MemoryTokenStore(), config: ApiConfig(), onSessionExpired: () {}, adapter: a);

    test('invite info is a GET without a bearer token', () async {
      final adapter = FakeAdapter((_) => FakeResponse(200, '{"societyName":"Green","flatNumber":"101","role":"RESIDENT"}'));
      final info = await DioRegistrationRepository(client(adapter)).inviteInfo(_t);
      expect(adapter.calls.single.method, 'GET');
      expect(adapter.calls.single.path, '/invite/$_t/info');
      expect(adapter.calls.single.headers['Authorization'], isNull);
      expect(info.societyName, 'Green');
      expect(info.flatNumber, '101');
      expect(info.role, 'RESIDENT');
    });

    test('an unknown code surfaces as a 404 ApiError', () async {
      final adapter = FakeAdapter((_) => FakeResponse(404, '{"status":404,"message":"Invite not found"}'));
      await expectLater(
        DioRegistrationRepository(client(adapter)).inviteInfo(_t),
        throwsA(isA<ApiError>().having((e) => e.status, 'status', 404)),
      );
    });

    test('resident registration posts the body and reads the result', () async {
      final adapter = FakeAdapter((_) => FakeResponse(201,
          '{"residentId":"r","aptCode":"GVA-0001","email":"a@x.com","locationMatch":"GREEN","societyId":"s"}'));
      final done = await DioRegistrationRepository(client(adapter)).registerResident({'token': _t});
      expect(adapter.calls.single.path, '/residents/register');
      expect(adapter.calls.single.data, {'token': _t});
      expect(done.aptCode, 'GVA-0001');
      expect(done.locationMatch, 'GREEN');
    });
  });

  group('email verification', () {
    ApiClient client(FakeAdapter a) =>
        ApiClient(tokenStore: MemoryTokenStore(), config: ApiConfig(), onSessionExpired: () {}, adapter: a);

    test('the repository asks for a REGISTRATION code and trades it for the token', () async {
      final adapter = FakeAdapter((o) => o.path == '/auth/otp/verify'
          ? FakeResponse(200, '{"verified":true,"verificationToken":"tok-1"}')
          : FakeResponse(200, ''));
      final repo = DioRegistrationRepository(client(adapter));
      await repo.sendEmailCode('a@x.com');
      final token = await repo.verifyEmailCode('a@x.com', '123456');
      expect(adapter.calls[0].path, '/auth/otp/send');
      expect(adapter.calls[0].data, {'identifier': 'a@x.com', 'purpose': 'REGISTRATION'});
      expect(adapter.calls[0].headers['Authorization'], isNull);
      expect(adapter.calls[1].path, '/auth/otp/verify');
      expect(adapter.calls[1].data, {'identifier': 'a@x.com', 'purpose': 'REGISTRATION', 'otp': '123456'});
      expect(token, 'tok-1');
    });

    test('a code is good only for the address it was sent to, in any case', () async {
      final repo = _FakeRepo();
      final v = EmailVerification(repo);
      await v.sendCode(' New.Person@X.com ');
      expect(repo.codesSentTo, ['new.person@x.com']);
      expect(v.stage, EmailVerifyStage.codeSent);

      await v.confirm('000000', 'new.person@x.com');
      expect(v.stage, EmailVerifyStage.codeSent);
      expect(v.error, contains('wrong or has expired'));

      await v.confirm('123456', 'NEW.PERSON@x.com');
      expect(v.isVerifiedFor('new.person@X.COM'), isTrue);
      expect(v.token, 'proof-for-new.person@x.com');

      v.emailChanged('other@x.com');
      expect(v.stage, EmailVerifyStage.idle);
      expect(v.isVerifiedFor('new.person@x.com'), isFalse);
      expect(v.token, isNull);
    });

    test('an invalid address is not sent', () async {
      final repo = _FakeRepo();
      final v = EmailVerification(repo);
      await v.sendCode('not-an-email');
      expect(repo.codesSentTo, isEmpty);
      expect(v.error, isNotNull);
    });

    testWidgets('the staff form refuses an unverified email, then sends the token', (tester) async {
      tester.view.physicalSize = const Size(800, 2400);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final repo = _FakeRepo(info: const InviteInfo(role: 'ACCOUNTANT', societyName: 'Green Valley'));
      await tester.pumpWidget(_app(const InviteScreen(initialCode: '/register/admin?token=$_t'), repo: repo));
      await tester.pumpAndSettle();

      Future<void> type(String label, String text) =>
          tester.enterText(find.widgetWithText(TextFormField, label), text);
      await type('Full name', 'New Person');
      await type('Email', 'New.Person@X.com');
      await type('Mobile number', '9876543210');
      await type('Password', 'Password123');
      await type('Confirm password', 'Password123');

      await tester.ensureVisible(find.text('Create account'));
      await tester.tap(find.text('Create account'));
      await tester.pumpAndSettle();
      expect(find.text('Verify your email with the code we sent first.'), findsOneWidget);
      expect(repo.adminBodies, isEmpty);

      await tester.ensureVisible(find.text('Email me a code'));
      await tester.tap(find.text('Email me a code'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('email-code')), '123456');
      await tester.ensureVisible(find.text('Verify email'));
      await tester.tap(find.text('Verify email'));
      await tester.pumpAndSettle();
      expect(find.text('Email verified'), findsOneWidget);

      await tester.ensureVisible(find.text('Create account'));
      await tester.tap(find.text('Create account'));
      await tester.pumpAndSettle();
      expect(repo.adminBodies.single['email'], 'new.person@x.com');
      expect(repo.adminBodies.single['emailVerificationToken'], 'proof-for-new.person@x.com');
      expect(repo.adminBodies.single.containsKey('lat'), isFalse, reason: 'no location was captured');
      expect(find.text('Sign in now'), findsOneWidget, reason: 'ACTIVE: can sign in straight away');
    });

    test('an invite asks the server to email its own address', () async {
      final adapter = FakeAdapter((o) => o.path.endsWith('/verify')
          ? FakeResponse(200, '{"verified":true,"verificationToken":"tok-2"}')
          : FakeResponse(200, ''));
      final repo = DioRegistrationRepository(client(adapter));
      await repo.sendInviteCode(_t);
      expect(await repo.verifyInviteCode(_t, '123456'), 'tok-2');
      expect(adapter.calls.map((x) => x.path), ['/invite/$_t/email-code', '/invite/$_t/email-code/verify']);
      expect(adapter.calls[1].data, {'otp': '123456'});
      expect(adapter.calls[0].headers['Authorization'], isNull);
    });

    testWidgets("the invite's address is filled in, locked, and never sent by the app", (tester) async {
      tester.view.physicalSize = const Size(800, 2400);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final repo = _FakeRepo(info: const InviteInfo(role: 'ADMIN', societyName: 'Green Valley', maskedEmail: 'a***@gmail.com'))
        ..adminStatus = 'PENDING_APPROVAL';
      await tester.pumpWidget(_app(const InviteScreen(initialCode: _t), repo: repo));
      await tester.pumpAndSettle();

      final field = find.widgetWithText(TextFormField, 'Email');
      expect(find.descendant(of: field, matching: find.text('a***@gmail.com')), findsOneWidget);
      expect(tester.widget<TextField>(find.descendant(of: field, matching: find.byType(TextField))).readOnly, isTrue);

      for (final (label, text) in [
        ('Full name', 'New Person'),
        ('Mobile number', '9876543210'),
        ('Password', 'Password123'),
        ('Confirm password', 'Password123'),
      ]) {
        await tester.enterText(find.widgetWithText(TextFormField, label), text);
      }
      await tester.ensureVisible(find.text('Email me a code'));
      await tester.tap(find.text('Email me a code'));
      await tester.pumpAndSettle();
      expect(repo.inviteCodes, [_t]);
      expect(repo.codesSentTo, isEmpty);
      await tester.enterText(find.byKey(const Key('email-code')), '123456');
      await tester.ensureVisible(find.text('Verify email'));
      await tester.tap(find.text('Verify email'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Create account'));
      await tester.tap(find.text('Create account'));
      await tester.pumpAndSettle();

      expect(repo.adminBodies.single.containsKey('email'), isFalse);
      expect(repo.adminBodies.single['emailVerificationToken'], 'proof-for-invite');
      expect(find.textContaining('approves every staff account'), findsOneWidget);
    });

    testWidgets('a staff registration waiting for approval says so and offers no sign-in', (tester) async {
      tester.view.physicalSize = const Size(800, 2400);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      final repo = _FakeRepo(info: const InviteInfo(role: 'ACCOUNTANT', societyName: 'Green Valley'))
        ..adminStatus = 'PENDING_APPROVAL';
      await tester.pumpWidget(_app(const InviteScreen(initialCode: '/register/admin?token=$_t'), repo: repo));
      await tester.pumpAndSettle();

      Future<void> type(String label, String text) =>
          tester.enterText(find.widgetWithText(TextFormField, label), text);
      await type('Full name', 'New Person');
      await type('Email', 'new.person@x.com');
      await type('Mobile number', '9876543210');
      await type('Password', 'Password123');
      await type('Confirm password', 'Password123');
      await tester.ensureVisible(find.text('Email me a code'));
      await tester.tap(find.text('Email me a code'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('email-code')), '123456');
      await tester.ensureVisible(find.text('Verify email'));
      await tester.tap(find.text('Verify email'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Create account'));
      await tester.tap(find.text('Create account'));
      await tester.pumpAndSettle();

      expect(find.textContaining('waiting for approval'), findsOneWidget);
      expect(find.text('Sign in now'), findsNothing);
      expect(find.text('Back to login'), findsOneWidget);
    });
  });

  test('GeoPoint sends a null accuracy for typed coordinates', () {
    expect(const GeoPoint(12.5, 77.5).toJson(), {'lat': 12.5, 'lng': 77.5, 'locationAccuracyM': null});
    expect(const GeoPoint(12.5, 77.5, accuracyM: 8.6).toJson()['locationAccuracyM'], 9);
  });

  test('permission answers map to problems', () {
    expect(problemFor(LocationPermission.whileInUse), isNull);
    expect(problemFor(LocationPermission.always), isNull);
    expect(problemFor(LocationPermission.denied), GpsProblem.denied);
    expect(problemFor(LocationPermission.unableToDetermine), GpsProblem.denied);
    expect(problemFor(LocationPermission.deniedForever), GpsProblem.deniedForever);
  });

  group('InviteScreen', () {
    testWidgets('a messy pasted code is cleaned, looked up, and the invite is shown', (tester) async {
      final repo = _FakeRepo(info: const InviteInfo(role: 'RESIDENT', societyName: 'Green Valley', flatNumber: '101'));
      await tester.pumpWidget(_app(const InviteScreen(), repo: repo));
      await tester.enterText(find.byType(TextField), '  ${_t.toUpperCase()}\n');
      await tester.ensureVisible(find.text('Continue'));
      await tester.tap(find.text('Continue'));
      await tester.pumpAndSettle();
      expect(repo.looked, [_t]);
      expect(find.text('Green Valley · Flat 101'), findsOneWidget);
      expect(find.textContaining('Role assigned: Resident', findRichText: true), findsOneWidget);
      expect(find.text('Choose move-in date'), findsOneWidget);
    });

    testWidgets('a staff invite shows the account form without resident fields', (tester) async {
      final repo = _FakeRepo(info: const InviteInfo(role: 'ACCOUNTANT', societyName: 'Green Valley'));
      await tester.pumpWidget(_app(const InviteScreen(initialCode: '/register/admin?token=$_t'), repo: repo));
      await tester.pumpAndSettle();
      expect(repo.looked, [_t]);
      expect(find.textContaining('Role assigned: Accountant', findRichText: true), findsOneWidget);
      expect(find.text('Choose move-in date'), findsNothing);
    });

    for (final role in ['RESIDENT', 'ACCOUNTANT']) {
      testWidgets('leaving the $role invite form before using it does not throw', (tester) async {
        final repo = _FakeRepo(info: InviteInfo(role: role, societyName: 'Green Valley', flatNumber: '101'));
        await tester.pumpWidget(_app(const InviteScreen(initialCode: _t), repo: repo));
        await tester.pumpAndSettle();
        expect(find.textContaining('Green Valley'), findsOneWidget);
        // Unmount the whole screen: dispose() runs before the form was ever used.
        await tester.pumpWidget(const SizedBox.shrink());
        expect(tester.takeException(), isNull);
      });
    }

    testWidgets('garbage is rejected without calling the server', (tester) async {
      final repo = _FakeRepo();
      await tester.pumpWidget(_app(const InviteScreen(), repo: repo));
      await tester.enterText(find.byType(TextField), 'my flat is 101');
      await tester.ensureVisible(find.text('Continue'));
      await tester.tap(find.text('Continue'));
      await tester.pump();
      expect(repo.looked, isEmpty);
      expect(find.textContaining('That is not an invite code'), findsOneWidget);
    });

    testWidgets('an expired or used invite gets a plain message', (tester) async {
      final repo = _FakeRepo(fail: const ApiError('Invite is expired or already used', status: 400));
      await tester.pumpWidget(_app(const InviteScreen(), repo: repo));
      await tester.enterText(find.byType(TextField), _t);
      await tester.ensureVisible(find.text('Continue'));
      await tester.tap(find.text('Continue'));
      await tester.pumpAndSettle();
      expect(find.textContaining('expired or was already used'), findsOneWidget);
    });
  });

  group('GpsCapture', () {
    Widget capture(LocationSource src, {bool manual = false}) {
      GeoPoint? value;
      return _app(
        StatefulBuilder(
          builder: (_, setState) => Scaffold(
            body: GpsCapture(
              rationale: 'Why we ask',
              value: value,
              allowManual: manual,
              onChanged: (p) => setState(() => value = p),
            ),
          ),
        ),
        location: src,
      );
    }

    testWidgets('explains why before asking, then shows the fix', (tester) async {
      await tester.pumpWidget(capture(_FakeLocation(point: const GeoPoint(12.97, 77.59, accuracyM: 12))));
      expect(find.text('Why we ask'), findsOneWidget);
      await tester.ensureVisible(find.text('Use my location'));
      await tester.tap(find.text('Use my location'));
      await tester.pumpAndSettle();
      expect(find.text('Location captured'), findsOneWidget);
      expect(find.textContaining('about 12 m'), findsOneWidget);
    });

    testWidgets('a refusal explains and offers a retry', (tester) async {
      await tester.pumpWidget(capture(_FakeLocation(problem: GpsProblem.denied)));
      await tester.ensureVisible(find.text('Use my location'));
      await tester.tap(find.text('Use my location'));
      await tester.pumpAndSettle();
      expect(find.textContaining('permission was not given'), findsOneWidget);
      expect(find.text('Try again'), findsOneWidget);
      expect(find.text('Open app settings'), findsNothing);
    });

    testWidgets('a permanent refusal offers the app settings', (tester) async {
      final src = _FakeLocation(problem: GpsProblem.deniedForever);
      await tester.pumpWidget(capture(src));
      await tester.ensureVisible(find.text('Use my location'));
      await tester.tap(find.text('Use my location'));
      await tester.pumpAndSettle();
      expect(find.textContaining('blocked for this app'), findsOneWidget);
      await tester.ensureVisible(find.text('Open app settings'));
      await tester.tap(find.text('Open app settings'));
      expect(src.appSettings, 1);
    });

    testWidgets('typed coordinates are checked, then used', (tester) async {
      await tester.pumpWidget(capture(_FakeLocation(problem: GpsProblem.deniedForever), manual: true));
      await tester.ensureVisible(find.text('Enter coordinates instead'));
      await tester.tap(find.text('Enter coordinates instead'));
      await tester.pumpAndSettle();
      await tester.enterText(find.widgetWithText(TextField, 'Latitude'), '95');
      await tester.enterText(find.widgetWithText(TextField, 'Longitude'), '77.59');
      await tester.ensureVisible(find.text('Use these coordinates'));
      await tester.tap(find.text('Use these coordinates'));
      await tester.pump();
      expect(find.textContaining('between -90 and 90'), findsOneWidget);
      await tester.enterText(find.widgetWithText(TextField, 'Latitude'), '12.97');
      await tester.ensureVisible(find.text('Use these coordinates'));
      await tester.tap(find.text('Use these coordinates'));
      await tester.pumpAndSettle();
      expect(find.text('Coordinates entered'), findsOneWidget);
    });

    testWidgets('without allowManual there is no typed fallback', (tester) async {
      await tester.pumpWidget(capture(_FakeLocation(problem: GpsProblem.denied)));
      expect(find.text('Enter coordinates instead'), findsNothing);
    });
  });
}
