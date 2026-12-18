import 'dart:convert';

import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/utr_payment.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import '../../../helpers/fake_adapter.dart';

final _today = DateTime(2026, 5, 20);

const _may = BillToPay(id: 'b1', billingMonth: '2026-05-01', payablePaise: 250050);
const _april = BillToPay(id: 'b0', billingMonth: '2026-04-01', payablePaise: 1000);

Bill _bill(String id, String month, {String status = 'PENDING'}) => Bill(
    id: id, billingMonth: month, baseAmountPaise: 1000, lateFeePaise: 0, totalPaise: 1000, amountPaidPaise: 200, status: status);

UtrFormCheck _check({String amount = '2500.50', String utr = '4123 4567 8901', DateTime? date, String note = ''}) =>
    checkUtrForm(
        bills: [_may], amountTexts: {'b1': amount}, utr: utr, date: date ?? _today, note: note, today: _today);

Payment _p(String status, String? at, {String? note, String bill = 'b1'}) => Payment(
    id: '$status$at', billId: bill, amountPaise: 1, status: status,
    submittedAt: at == null ? null : DateTime.parse(at), reviewNote: note);

void main() {
  group('checkUtrForm', () {
    test('a valid form gives the amount in paise', () {
      expect(_check().ok, isTrue);
      expect(_check().allocations, [(billId: 'b1', amountPaise: 250050)]);
    });

    test('L2: the extra is optional, in paise, and never negative', () {
      UtrFormCheck withExtra(String extra) => checkUtrForm(
          bills: [_may], amountTexts: {'b1': '2500.50'}, utr: '412345678901', date: _today, note: '', extra: extra, today: _today);
      expect(withExtra('').extraPaise, 0);
      expect(withExtra('').ok, isTrue);
      expect(withExtra('500').extraPaise, 50000);
      for (final bad in ['-5', 'abc', '1.234']) {
        expect(withExtra(bad).extraError, isNotNull, reason: bad);
        expect(withExtra(bad).ok, isFalse, reason: bad);
      }
    });

    test('the amount is above zero and at most what the bill needs', () {
      for (final bad in ['', '0', '-1', 'abc', '2500.51', '1.234']) {
        expect(_check(amount: bad).amountErrors.keys, ['b1'], reason: bad);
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

    test('no future date, and at most 180 days before the bill month', () {
      expect(_check(date: DateTime(2026, 5, 21)).dateError, isNotNull);
      expect(_check(date: DateTime(2025, 11, 2)).ok, isTrue);
      expect(_check(date: DateTime(2025, 11, 1)).dateError, isNotNull);
    });

    test('several bills: each amount is checked against its own bill, and the latest month decides the date', () {
      UtrFormCheck check(String april, {DateTime? date}) => checkUtrForm(
          bills: const [_april, _may], amountTexts: {'b0': april, 'b1': '2500.50'}, utr: '412345678901',
          date: date ?? _today, note: '', today: _today);
      expect(check('10').ok, isTrue);
      expect(check('10').allocations, [(billId: 'b0', amountPaise: 1000), (billId: 'b1', amountPaise: 250050)]);
      expect(check('10.01').amountErrors.keys, ['b0']);
      expect(check('10', date: DateTime(2025, 11, 1)).dateError, contains('the latest of these bills'));
    });

    test('the note has a limit', () => expect(_check(note: 'x' * 501).noteError, isNotNull));
  });

  test('today is the date in India', () {
    expect(indiaToday(DateTime.utc(2026, 5, 19, 20)), DateTime(2026, 5, 20));
  });

  test('bills to pay: oldest first, less what waits, without full queues', () {
    Payment p(String bill, int paise, [String status = 'SUBMITTED']) =>
        Payment(id: 'p', billId: bill, amountPaise: paise, status: status);
    final list = billsToPay([
      _bill('may', '2026-05-01'), _bill('apr', '2026-04-01'), _bill('void', '2026-03-01', status: 'VOID'),
      _bill('full', '2026-02-01'), _bill('three', '2026-01-01'),
    ], [p('may', 300), p('may', 100, 'FAILED'), p('full', 800), p('three', 1), p('three', 1), p('three', 1)]);
    expect([for (final b in list) (b.id, b.payablePaise)], [('apr', 800), ('may', 500)]);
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

    Future<void> submit(DuesRepository r) => r.submitPayment(
        allocations: [(billId: 'b1', amountPaise: 250050)], method: 'UPI', utr: '412345678901', paymentDate: '2026-05-20');

    test('sends paise and leaves out an empty note', () async {
      final (r, a) = repo((_) => FakeResponse(200,
          '{"id":"p1","billId":"b1","amountPaise":250050,"status":"SUBMITTED","submittedAt":"2026-05-20T10:00:00Z"}'));
      await submit(r);
      expect(a.calls.single.path, '/resident/accounting/payments/submit');
      final sent = a.calls.single.data;
      expect(sent is String ? jsonDecode(sent) : sent, {
        'allocations': [{'billId': 'b1', 'amountPaise': 250050}], 'paymentMethod': 'UPI', 'utr': '412345678901', 'paymentDate': '2026-05-20',
      });
    });

    test('L2: an extra is sent in paise, and only when there is one', () async {
      final (r, a) = repo((_) => FakeResponse(200, '{}'));
      await r.submitPayment(allocations: [(billId: 'b1', amountPaise: 250050)], method: 'UPI', utr: '412345678901',
          paymentDate: '2026-05-20', extraPaise: 50000);
      final sent = a.calls.single.data;
      expect((sent is String ? jsonDecode(sent) : sent)['extraPaise'], 50000);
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
