import 'dart:typed_data';

import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/settings/payment_details_screen.dart';
import 'package:apartment_ledger/features/admin/settings/payment_details_validation.dart';
import 'package:apartment_ledger/features/admin/settings/settings_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

const _saved = PaymentDetails(
    payeeName: 'Green Park CHS', upiVpa: 'greenpark@okaxis', bankAccountNumber: '123456789012', ifsc: 'HDFC0001234',
    upiQrS3Key: 'societies/s/payment-qr/q.png', configured: true);

class _Repo extends Fake implements SettingsRepository {
  final sent = <PaymentDetails>[];
  ApiError? failWith;
  @override
  Future<PaymentDetails> paymentDetails() async => _saved;
  @override
  Future<PaymentDetails> savePaymentDetails(PaymentDetails d) async {
    if (failWith != null) throw failWith!;
    sent.add(d);
    return d;
  }
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  tester.view.physicalSize = const Size(800, 2000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), settingsRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: PaymentDetailsScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
}

Finder _field(String label) => find.widgetWithText(TextField, label);

Future<void> _save(WidgetTester tester) async {
  await tester.tap(find.text('Save payment details'));
  await tester.pumpAndSettle();
}

void main() {
  group('checkPaymentDetails', () {
    Iterable<String> errors({String upi = '', String account = '', String ifsc = '', String payee = ''}) =>
        checkPaymentDetails(PaymentDetails(upiVpa: upi, bankAccountNumber: account, ifsc: ifsc, payeeName: payee)).errors.keys;

    test('the same patterns as the server', () {
      for (final bad in ['society', 'a@okaxis', 'a b@okaxis', 'soc@ok1', 'soc@']) {
        expect(errors(upi: bad), ['upiVpa'], reason: bad);
      }
      for (final bad in ['12345', '1' * 19, '12345X']) {
        expect(errors(account: bad, ifsc: 'HDFC0001234'), ['bankAccountNumber'], reason: bad);
      }
      for (final bad in ['HDFC1001234', 'HDF00001234', 'HDFC000123']) {
        expect(errors(account: '123456', ifsc: bad), ['ifsc'], reason: bad);
      }
      expect(errors(payee: 'x' * 101), ['payeeName']);
    });

    test('the account number and the IFSC go together; everything may be empty', () {
      expect(errors(account: '123456'), ['ifsc']);
      expect(errors(ifsc: 'HDFC0001234'), ['bankAccountNumber']);
      expect(errors(), isEmpty);
    });

    test('spaces go and the IFSC is in capitals', () {
      final d = checkPaymentDetails(const PaymentDetails(bankAccountNumber: '1234 5678', ifsc: ' hdfc0001234 ')).details!;
      expect((d.bankAccountNumber, d.ifsc), ('12345678', 'HDFC0001234'));
    });
  });

  test('the QR image is a PNG or JPEG of at most 1 MB', () {
    expect(checkQrImage('qr.png', Uint8List(maxQrBytes)).contentType, 'image/png');
    expect(checkQrImage('qr.JPG', Uint8List(1)).contentType, 'image/jpeg');
    for (final (name, size) in [('qr.webp', 1), ('qr.pdf', 1), ('qr.png', 0), ('qr.png', maxQrBytes + 1)]) {
      expect(() => checkQrImage(name, Uint8List(size)), throwsA(isA<ApiError>()), reason: '$name $size');
    }
  });

  testWidgets('a bad IFSC is refused before sending; a good one is saved with every other field', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    await tester.enterText(_field('IFSC'), 'bad');
    await _save(tester);
    expect(find.text('Enter a valid IFSC, for example HDFC0001234.'), findsOneWidget);
    expect(repo.sent, isEmpty);

    await tester.enterText(_field('IFSC'), 'icic0001234');
    await _save(tester);
    expect(repo.sent.single.toJson(), {
      'payeeName': 'Green Park CHS', 'upiVpa': 'greenpark@okaxis', 'bankAccountName': '',
      'bankAccountNumber': '123456789012', 'ifsc': 'ICIC0001234', 'bankName': '',
      'upiQrS3Key': 'societies/s/payment-qr/q.png',
    });
    expect(find.textContaining('Payment details saved.'), findsOneWidget);
  });

  testWidgets('removing the QR sends an empty key', (tester) async {
    final repo = await _open(tester, AppRole.superAdmin);
    await tester.tap(find.text('Remove'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Not saved yet.'), findsOneWidget);
    await _save(tester);
    expect(repo.sent.single.upiQrS3Key, '');
  });

  testWidgets('the server message is shown when saving fails', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    repo.failWith = const ApiError('The server had a problem.', status: 500);
    await _save(tester);
    expect(find.text('The server had a problem.'), findsOneWidget);
  });

  for (final role in [AppRole.accountant, AppRole.auditor]) {
    testWidgets('${role.name} sees the details but cannot change them', (tester) async {
      await _open(tester, role);
      expect(find.text('greenpark@okaxis'), findsOneWidget);
      expect(find.text('Only a society admin can change these.'), findsOneWidget);
      expect(find.byType(TextField), findsNothing);
      expect(find.text('Save payment details'), findsNothing);
    });
  }
}
