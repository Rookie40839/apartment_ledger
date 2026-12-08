import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:razorpay_flutter/razorpay_flutter.dart';

import 'dues_repository.dart';

enum CheckoutOutcome { success, cancelled, failed }

class CheckoutResult {
  const CheckoutResult(this.outcome, [this.message]);
  final CheckoutOutcome outcome;
  final String? message;
}

/// Opens payment checkout. Split from the controller so tests need no plugin.
abstract class CheckoutLauncher {
  Future<CheckoutResult> open(RazorpayOrder order);
}

class RazorpayCheckoutLauncher implements CheckoutLauncher {
  @override
  Future<CheckoutResult> open(RazorpayOrder order) {
    final done = Completer<CheckoutResult>();
    final razorpay = Razorpay();
    void finish(CheckoutResult r) {
      if (!done.isCompleted) done.complete(r);
    }

    razorpay.on(Razorpay.EVENT_PAYMENT_SUCCESS, (PaymentSuccessResponse _) {
      finish(const CheckoutResult(CheckoutOutcome.success));
    });
    razorpay.on(Razorpay.EVENT_PAYMENT_ERROR, (PaymentFailureResponse r) {
      if (r.code == Razorpay.PAYMENT_CANCELLED) {
        finish(const CheckoutResult(CheckoutOutcome.cancelled));
      } else {
        finish(CheckoutResult(CheckoutOutcome.failed, r.message ?? 'The payment did not go through.'));
      }
    });
    razorpay.on(Razorpay.EVENT_EXTERNAL_WALLET, (ExternalWalletResponse _) {});

    try {
      razorpay.open({
        'key': order.keyId,
        'order_id': order.orderId,
        'amount': order.amount,
        'currency': order.currency,
        'name': order.name ?? 'ApartmentLedger',
        'description': order.description ?? 'Maintenance dues',
        'prefill': {
          'name': order.prefillName ?? '',
          'email': order.prefillEmail ?? '',
          'contact': order.prefillContact ?? '',
        },
        'theme': {'color': '#6366F1'},
      });
    } catch (_) {
      finish(const CheckoutResult(CheckoutOutcome.failed, 'Could not open the payment screen.'));
    }
    return done.future.whenComplete(razorpay.clear);
  }
}

final checkoutLauncherProvider = Provider<CheckoutLauncher>((ref) => RazorpayCheckoutLauncher());
