import 'dart:convert';

import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/utr_payment.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import '../../../helpers/fake_adapter.dart';

final _today = DateTime(2026, 5, 20);

UtrFormCheck _check({String amount = '2500.50', String utr = '4123 4567 8901', DateTime? date, String note = ''}) =>
    checkUtrForm(
        amountText: amount, utr: utr, date: date ?? _today, note: note,
        payablePaise: 250050, billingMonth: '2026-05-01', today: _today);

Payment _p(String status, String? at, {String? note, String bill = 'b1'}) => Payment(
    id: '$status$at', billId: bill, amountPaise: 1, status: status,
    submittedAt: at == null ? null : DateTime.parse(at), reviewNote: note);

void main() {
  group('checkUtrForm', () {
    test('a valid form gives the amount in paise', () {
      expect(_check().ok, isTrue);
      expect(_check().amountPaise, 250050);
    });

    test('the amount is above zero and at most what the bill needs', () {
      for (final bad in ['', '0', '-1', 'abc', '2500.51', '1.234']) {
        expect(_check(amount: bad).amountError, isNotNull, reason: bad);
      }
      expect(_check(amount: '0.01').ok, isTrue);
    });

    test('the UTR is 6 to 30 letters and digits, ignoring spaces', () {
      for (final bad in ['', '12345', '1234-5678', 'x' * 31]) {
        expect(_check(utr: bad).utrError, isNotNull, reason: bad);
      }
      for (final ok in ['123456', 'x' * 30, 'ab 12 cd']) {
        expect(_check(utr: ok).ok, isTrue, reason: ok);
      }
    });

    test('no future date, and at most 31 days before the bill month', () {
      expect(_check(date: DateTime(2026, 5, 21)).dateError, isNotNull);
      expect(_check(date: DateTime(2026, 3, 31)).ok, isTrue);
      expect(_check(date: DateTime(2026, 3, 30)).dateError, isNotNull);
    });

    test('the note has a limit', () => expect(_check(note: 'x' * 501).noteError, isNotNull));
  });

  test('today is the date in India', () {
    expect(indiaToday(DateTime.utc(2026, 5, 19, 20)), DateTime(2026, 5, 20));
  });

  test('a waiting payment wins; else the latest one decides', () {
    expect(billSubmission('b1', const []), isNull);
    expect(billSubmission('b1', [_p('SUBMITTED', '2026-05-02T10:00:00Z', bill: 'other')]), isNull);
    expect(
        billSubmission('b1', [_p('FAILED', '2026-05-03T10:00:00Z', note: 'x'), _p('SUBMITTED', '2026-05-02T10:00:00Z')])!.label,
        'Payment submitted');
    expect(
        billSubmission('b1', [_p('CONFIRMED', '2026-05-02T10:00:00Z'), _p('FAILED', '2026-05-03T10:00:00Z', note: 'Wrong UTR')])!
            .label,
        'Rejected: Wrong UTR');
    expect(billSubmission('b1', [_p('FAILED', '2026-05-02T10:00:00Z'), _p('CONFIRMED', '2026-05-03T10:00:00Z')]), isNull);
    expect(billSubmission('b1', [_p('FAILED', null)]), isNull);
  });

  group('the repository', () {
    (DuesRepository, FakeAdapter) repo(FakeResponse Function(RequestOptions) handler) {
      final adapter = FakeAdapter(handler);
      return (DioDuesRepository(Dio()..httpClientAdapter = adapter), adapter);
    }

    Future<Payment> submit(DuesRepository r) => r.submitPayment(
        billId: 'b1', amountPaise: 250050, method: 'UPI', utr: '412345678901', paymentDate: '2026-05-20');

    test('sends paise and leaves out an empty note', () async {
      final (r, a) = repo((_) => FakeResponse(200,
          '{"id":"p1","billId":"b1","amountPaise":250050,"status":"SUBMITTED","submittedAt":"2026-05-20T10:00:00Z"}'));
      final p = await submit(r);
      expect(p.isWaiting, isTrue);
      expect(p.submittedAt, isNotNull);
      expect(a.calls.single.path, '/resident/accounting/payments/submit');
      final sent = a.calls.single.data;
      expect(sent is String ? jsonDecode(sent) : sent, {
        'billId': 'b1', 'amountPaise': 250050, 'paymentMethod': 'UPI', 'utr': '412345678901', 'paymentDate': '2026-05-20',
      });
    });

    test('400 and 409 carry the server message', () async {
      for (final (status, message) in [(409, 'This UTR was already submitted'), (400, 'The amount is too high')]) {
        final (r, _) = repo((_) => FakeResponse(status, '{"message":"$message"}'));
        await expectLater(submit(r),
            throwsA(isA<ApiError>().having((e) => e.message, 'message', message).having((e) => e.status, 'status', status)));
      }
    });

    test('reads the payment details for the bill', () async {
      final (r, a) = repo((_) => FakeResponse(200,
          '{"configured":true,"upiVpa":"soc@okaxis","payablePaise":100,"upiLink":"upi://pay?pa=soc@okaxis","ifsc":null}'));
      final d = await r.paymentDetails('b1');
      expect((d.configured, d.upiVpa, d.payablePaise, d.ifsc), (true, 'soc@okaxis', 100, null));
      expect(a.calls.single.queryParameters, {'billId': 'b1'});
    });
  });
}
