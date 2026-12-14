import { useCallback, useEffect, useRef, useState } from 'react';
import { useRazorpay } from 'react-razorpay';
import type { CurrencyCode } from 'react-razorpay/dist/constants/currency';
import { dues, type RazorpayOrder } from '../services/dues';
import { apiMessage } from '../services/errors';
import { isPaid, waitUntilPaid } from '../services/paymentPoll';

export type PaymentPhase = 'idle' | 'creatingOrder' | 'checkout' | 'pending' | 'paid' | 'failed';

export interface PaymentState {
  phase: PaymentPhase;
  billId?: string;
  error?: string;
}

type CheckoutOutcome = { outcome: 'success' } | { outcome: 'cancelled' } | { outcome: 'failed'; message: string };

/**
 * One online payment at a time, like the mobile PaymentController. After Checkout reports success
 * the state stays 'pending' until the bill itself shows paid on the server (the webhook did it).
 */
export const usePayment = (onPaid?: () => void) => {
  const { Razorpay, isLoading: checkoutLoading, error: checkoutScriptError } = useRazorpay();
  const [state, setState] = useState<PaymentState>({ phase: 'idle' });
  const phaseRef = useRef<PaymentPhase>('idle');
  const signal = useRef({ aborted: false });
  const onPaidRef = useRef(onPaid);
  useEffect(() => {
    onPaidRef.current = onPaid;
  }, [onPaid]);

  const set = useCallback((s: PaymentState) => {
    phaseRef.current = s.phase;
    setState(s);
  }, []);

  useEffect(() => {
    const s = signal.current;
    s.aborted = false;
    return () => {
      s.aborted = true; // leaving the page stops the polling
    };
  }, []);

  const openCheckout = useCallback(
    (order: RazorpayOrder) =>
      new Promise<CheckoutOutcome>((resolve) => {
        let settled = false;
        const done = (o: CheckoutOutcome) => {
          if (!settled) {
            settled = true;
            resolve(o);
          }
        };
        const rzp = new Razorpay({
          key: order.keyId,
          amount: order.amount,
          currency: (order.currency || 'INR') as CurrencyCode,
          name: order.name ?? 'ApartmentLedger',
          description: order.description,
          order_id: order.orderId,
          prefill: { name: order.prefillName, email: order.prefillEmail, contact: order.prefillContact },
          theme: { color: '#2563EB' },
          // The handler's ids and signature are not sent anywhere: only the webhook marks a bill paid.
          handler: () => done({ outcome: 'success' }),
          modal: { ondismiss: () => done({ outcome: 'cancelled' }) },
        });
        rzp.on('payment.failed', (r) => done({ outcome: 'failed', message: r.error?.description || 'Payment failed.' }));
        rzp.open();
      }),
    [Razorpay],
  );

  const billIsPaid = useCallback(async (billId: string) => {
    const bills = await dues.bills();
    return bills.some((b) => b.id === billId && isPaid(b));
  }, []);

  const pay = useCallback(
    async (billId: string) => {
      const p = phaseRef.current;
      if (p !== 'idle' && p !== 'failed') return; // double clicks land here
      set({ phase: 'creatingOrder', billId });

      let order: RazorpayOrder;
      try {
        order = await dues.createOrder(billId);
      } catch (e) {
        set({ phase: 'failed', billId, error: apiMessage(e, 'Could not start the payment.') });
        return;
      }

      set({ phase: 'checkout', billId });
      let result: CheckoutOutcome;
      try {
        result = await openCheckout(order);
      } catch {
        set({ phase: 'failed', billId, error: 'Could not open the payment window. Check your connection and try again.' });
        return;
      }
      if (result.outcome === 'cancelled') {
        set({ phase: 'idle' });
        return;
      }
      if (result.outcome === 'failed') {
        set({ phase: 'failed', billId, error: result.message });
        return;
      }

      set({ phase: 'pending', billId });
      const outcome = await waitUntilPaid(() => billIsPaid(billId), { signal: signal.current });
      if (outcome === 'paid' && phaseRef.current === 'pending') {
        set({ phase: 'paid', billId });
        onPaidRef.current?.();
      }
      // 'pending': stays pending; the user can press Check again.
    },
    [billIsPaid, openCheckout, set],
  );

  /** The "Check again" action shown while the payment is still pending. */
  const refresh = useCallback(async () => {
    const id = state.billId;
    if (phaseRef.current !== 'pending' || !id) return;
    try {
      if ((await billIsPaid(id)) && phaseRef.current === 'pending') {
        set({ phase: 'paid', billId: id });
        onPaidRef.current?.();
      }
    } catch {
      // still pending
    }
  }, [billIsPaid, set, state.billId]);

  const reset = useCallback(() => set({ phase: 'idle' }), [set]);

  return { state, pay, refresh, reset, checkoutLoading, checkoutScriptError };
};
