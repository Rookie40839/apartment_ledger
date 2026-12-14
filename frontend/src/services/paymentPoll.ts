/**
 * WB2: what the web does after Razorpay Checkout says the payment went through. Checkout success
 * only means the bank accepted it; the server marks the bill paid when Razorpay's webhook arrives.
 * So we ask for the bill every `intervalMs` until it shows paid or `timeoutMs` passes, the same as
 * mobile/lib/features/resident/dues/payment_controller.dart. The browser never marks anything paid.
 */

export interface BillLike {
  id: string;
  status: string;
  totalPaise: number;
  amountPaidPaise?: number | null;
}

export const outstandingPaise = (b: BillLike): number => b.totalPaise - (b.amountPaidPaise ?? 0);

export const isPaid = (b: BillLike): boolean =>
  b.status === 'PAID' || (b.status !== 'VOID' && b.totalPaise > 0 && (b.amountPaidPaise ?? 0) >= b.totalPaise);

export const isPayable = (b: BillLike): boolean =>
  !isPaid(b) && b.status !== 'VOID' && b.status !== 'CANCELLED' && outstandingPaise(b) > 0;

export interface PollOptions {
  intervalMs?: number;
  timeoutMs?: number;
  /** For tests. */
  now?: () => number;
  sleep?: (ms: number) => Promise<void>;
  /** Stop early (the page was left). */
  signal?: { aborted: boolean };
}

const defaultSleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

/**
 * Resolves 'paid' as soon as `checkPaid` says so, 'pending' when the time runs out (the user can
 * check again later), or 'aborted'. A failed check (network blip) counts as not paid yet.
 */
export const waitUntilPaid = async (
  checkPaid: () => Promise<boolean>,
  { intervalMs = 3000, timeoutMs = 60000, now = Date.now, sleep = defaultSleep, signal }: PollOptions = {},
): Promise<'paid' | 'pending' | 'aborted'> => {
  const deadline = now() + timeoutMs;
  for (;;) {
    if (signal?.aborted) return 'aborted';
    let paid = false;
    try {
      paid = await checkPaid();
    } catch {
      paid = false;
    }
    if (signal?.aborted) return 'aborted';
    if (paid) return 'paid';
    if (now() >= deadline) return 'pending';
    await sleep(intervalMs);
  }
};
