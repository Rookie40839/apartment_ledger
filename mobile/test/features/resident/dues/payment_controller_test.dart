import 'dart:async';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/resident/dues/dues_repository.dart';
import 'package:apartment_ledger/features/resident/dues/payment_controller.dart';
import 'package:apartment_ledger/features/resident/dues/razorpay_launcher.dart';

Bill _bill({String status = 'PENDING', int paid = 0}) => Bill(
      id: 'b1',
      billingMonth: '2026-11-01',
      baseAmountPaise: 500000,
      lateFeePaise: 0,
      totalPaise: 500000,
      amountPaidPaise: paid,
      status: status,
    );

const _order = RazorpayOrder(orderId: 'order_1', keyId: 'rzp_test_x', currency: 'INR', amount: 500000);

class _Repo implements DuesRepository {
  int createOrderCalls = 0;
  int billsCalls = 0;
  ApiError? createOrderError;
  // Called with the 1-based call number; returns the bill status the server reports.
  Bill Function(int call) billAt = (_) => _bill();

  @override
  Future<RazorpayOrder> createOrder(String billId) async {
    createOrderCalls++;
    if (createOrderError != null) throw createOrderError!;
    return _order;
  }

  @override
  Future<List<Bill>> bills() async => [billAt(++billsCalls)];

  @override
  Future<List<Payment>> payments() async => [];
  @override
  Future<List<LedgerEntry>> ledger() async => [];
  @override
  Future<Uint8List> receipt(String paymentId) async => Uint8List(0);
  @override
  Future<Uint8List> ledgerPdf() async => Uint8List(0);
  @override
  Future<int> advanceBalance() async => 0;
}

class _Launcher implements CheckoutLauncher {
  Completer<CheckoutResult> next = Completer();
  int opened = 0;
  @override
  Future<CheckoutResult> open(RazorpayOrder order) {
    opened++;
    return next.future;
  }
}

({ProviderContainer c, _Repo repo, _Launcher launcher}) _setup({
  Duration interval = const Duration(milliseconds: 5),
  Duration timeout = const Duration(milliseconds: 60),
}) {
  final repo = _Repo();
  final launcher = _Launcher();
  final c = ProviderContainer(overrides: [
    duesRepositoryProvider.overrideWithValue(repo),
    checkoutLauncherProvider.overrideWithValue(launcher),
    paymentTimingProvider.overrideWithValue(PaymentTiming(interval: interval, timeout: timeout)),
  ]);
  addTearDown(c.dispose);
  return (c: c, repo: repo, launcher: launcher);
}

PaymentPhase _phase(ProviderContainer c) => c.read(paymentControllerProvider).phase;

void main() {
  test('a second pay() while a payment is running is ignored', () async {
    final t = _setup();
    final n = t.c.read(paymentControllerProvider.notifier);

    final first = n.pay('b1');
    await Future<void>.delayed(Duration.zero);
    await n.pay('b1'); // double tap
    await n.pay('b2');

    expect(t.repo.createOrderCalls, 1);
    expect(t.launcher.opened, 1);
    expect(_phase(t.c), PaymentPhase.checkout);

    t.launcher.next.complete(const CheckoutResult(CheckoutOutcome.cancelled));
    await first;
  });

  test('cancelling checkout returns to idle', () async {
    final t = _setup();
    final f = t.c.read(paymentControllerProvider.notifier).pay('b1');
    await Future<void>.delayed(Duration.zero);
    t.launcher.next.complete(const CheckoutResult(CheckoutOutcome.cancelled));
    await f;
    expect(_phase(t.c), PaymentPhase.idle);
  });

  test('checkout success stays pending until the server shows the bill paid', () async {
    final t = _setup();
    t.repo.billAt = (call) => call < 3 ? _bill() : _bill(status: 'PAID', paid: 500000);
    final f = t.c.read(paymentControllerProvider.notifier).pay('b1');
    await Future<void>.delayed(Duration.zero);

    t.launcher.next.complete(const CheckoutResult(CheckoutOutcome.success));
    await Future<void>.delayed(const Duration(milliseconds: 2));
    expect(_phase(t.c), PaymentPhase.pending); // checkout said OK, server not yet

    await f;
    expect(_phase(t.c), PaymentPhase.paid);
    expect(t.repo.billsCalls, 3);
  });

  test('if the server never confirms it stays pending, and Refresh can finish it', () async {
    final t = _setup(timeout: const Duration(milliseconds: 20));
    final f = t.c.read(paymentControllerProvider.notifier).pay('b1');
    await Future<void>.delayed(Duration.zero);
    t.launcher.next.complete(const CheckoutResult(CheckoutOutcome.success));
    await f;
    expect(_phase(t.c), PaymentPhase.pending);

    t.repo.billAt = (_) => _bill(status: 'PAID', paid: 500000);
    await t.c.read(paymentControllerProvider.notifier).refresh();

    expect(_phase(t.c), PaymentPhase.paid);
  });

  test('a checkout failure shows its message and allows trying again', () async {
    final t = _setup();
    final n = t.c.read(paymentControllerProvider.notifier);
    final f = n.pay('b1');
    await Future<void>.delayed(Duration.zero);
    t.launcher.next.complete(const CheckoutResult(CheckoutOutcome.failed, 'Card declined'));
    await f;

    expect(_phase(t.c), PaymentPhase.failed);
    expect(t.c.read(paymentControllerProvider).error, 'Card declined');

    t.launcher.next = Completer();
    final retry = n.pay('b1');
    await Future<void>.delayed(Duration.zero);
    expect(t.repo.createOrderCalls, 2);
    t.launcher.next.complete(const CheckoutResult(CheckoutOutcome.cancelled));
    await retry;
  });

  test('an order that cannot be created fails without opening checkout', () async {
    final t = _setup();
    t.repo.createOrderError = const ApiError('Bill is not payable (status: PAID)', status: 400);

    await t.c.read(paymentControllerProvider.notifier).pay('b1');

    expect(_phase(t.c), PaymentPhase.failed);
    expect(t.c.read(paymentControllerProvider).error, contains('not payable'));
    expect(t.launcher.opened, 0);
  });

  group('Bill', () {
    test('outstanding and payable', () {
      final b = _bill(status: 'PARTIALLY_PAID', paid: 200000);
      expect(b.outstandingPaise, 300000);
      expect(b.isPayable, isTrue);
    });
    test('paid, void and fully-paid bills are not payable', () {
      expect(_bill(status: 'PAID', paid: 500000).isPayable, isFalse);
      expect(_bill(status: 'VOID').isPayable, isFalse);
      expect(_bill(status: 'OVERDUE', paid: 500000).isPayable, isFalse);
    });
    test('fromJson requires id, month, totals and status', () {
      final b = Bill.fromJson({
        'id': 'x',
        'billingMonth': '2026-11-01',
        'baseAmountPaise': 100,
        'totalPaise': 100,
        'status': 'PENDING',
      });
      expect(b.lateFeePaise, 0);
      expect(b.amountPaidPaise, 0);
      expect(() => Bill.fromJson({'id': 'x'}), throwsFormatException);
    });
  });
}
