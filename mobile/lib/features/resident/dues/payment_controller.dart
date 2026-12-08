import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/api_error.dart';
import 'dues_repository.dart';
import 'razorpay_launcher.dart';

enum PaymentPhase { idle, creatingOrder, checkout, pending, paid, failed }

class PaymentState {
  const PaymentState(this.phase, {this.billId, this.error});
  static const idle = PaymentState(PaymentPhase.idle);

  final PaymentPhase phase;
  final String? billId;
  final String? error;
}

class PaymentTiming {
  const PaymentTiming({this.interval = const Duration(seconds: 3), this.timeout = const Duration(seconds: 60)});
  final Duration interval;
  final Duration timeout;
}

final paymentTimingProvider = Provider<PaymentTiming>((ref) => const PaymentTiming());

final paymentControllerProvider =
    NotifierProvider<PaymentController, PaymentState>(PaymentController.new);

/// Runs one online payment at a time.
///
/// Checkout success only means the bank accepted the payment. The server marks
/// the bill paid when Razorpay's webhook arrives, so the controller waits in
/// [PaymentPhase.pending] until the bill itself shows as paid.
class PaymentController extends Notifier<PaymentState> {
  @override
  PaymentState build() => PaymentState.idle;

  Future<void> pay(String billId) async {
    final p = state.phase;
    if (p != PaymentPhase.idle && p != PaymentPhase.failed) return; // double taps land here
    state = PaymentState(PaymentPhase.creatingOrder, billId: billId);

    final RazorpayOrder order;
    try {
      order = await ref.read(duesRepositoryProvider).createOrder(billId);
    } on ApiError catch (e) {
      state = PaymentState(PaymentPhase.failed, billId: billId, error: e.message);
      return;
    }

    state = PaymentState(PaymentPhase.checkout, billId: billId);
    final result = await ref.read(checkoutLauncherProvider).open(order);
    switch (result.outcome) {
      case CheckoutOutcome.cancelled:
        state = PaymentState.idle;
      case CheckoutOutcome.failed:
        state = PaymentState(PaymentPhase.failed, billId: billId, error: result.message);
      case CheckoutOutcome.success:
        state = PaymentState(PaymentPhase.pending, billId: billId);
        await _waitForServer(billId);
    }
  }

  Future<void> _waitForServer(String billId) async {
    final timing = ref.read(paymentTimingProvider);
    final deadline = DateTime.now().add(timing.timeout);
    while (state.phase == PaymentPhase.pending) {
      if (await _billIsPaid(billId)) {
        if (state.phase == PaymentPhase.pending) state = PaymentState(PaymentPhase.paid, billId: billId);
        return;
      }
      if (!DateTime.now().isBefore(deadline)) return; // stay pending; the user can Refresh
      await Future<void>.delayed(timing.interval);
    }
  }

  Future<bool> _billIsPaid(String billId) async {
    try {
      final bills = await ref.read(duesRepositoryProvider).bills();
      return bills.any((b) => b.id == billId && b.isPaid);
    } on ApiError {
      return false; // a network blip while waiting is not a failed payment
    }
  }

  /// The "Refresh" action shown while the payment is still pending.
  Future<void> refresh() async {
    final id = state.billId;
    if (state.phase != PaymentPhase.pending || id == null) return;
    if (await _billIsPaid(id) && state.phase == PaymentPhase.pending) {
      state = PaymentState(PaymentPhase.paid, billId: id);
    }
  }

  void reset() => state = PaymentState.idle;
}
