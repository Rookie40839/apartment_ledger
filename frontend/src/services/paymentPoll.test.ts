import { test } from 'node:test';
import assert from 'node:assert/strict';
import { isPaid, isPayable, waitUntilPaid } from './paymentPoll.ts';

/** A fake clock: sleep moves time forward instead of waiting. */
const fakeClock = () => {
  let t = 0;
  const sleeps: number[] = [];
  return {
    now: () => t,
    sleep: async (ms: number) => {
      sleeps.push(ms);
      t += ms;
    },
    sleeps,
  };
};

test('resolves paid as soon as the bill shows paid', async () => {
  const clock = fakeClock();
  let calls = 0;
  const result = await waitUntilPaid(async () => ++calls === 3, clock);
  assert.equal(result, 'paid');
  assert.equal(calls, 3);
  assert.deepEqual(clock.sleeps, [3000, 3000]);
});

test('polls every 3 s for 60 s, then gives up as pending', async () => {
  const clock = fakeClock();
  let calls = 0;
  const result = await waitUntilPaid(async () => {
    calls++;
    return false;
  }, clock);
  assert.equal(result, 'pending');
  // checks at 0, 3, ..., 60 s: 21 checks, 20 sleeps of 3 s
  assert.equal(calls, 21);
  assert.equal(clock.sleeps.length, 20);
  assert.ok(clock.sleeps.every((ms) => ms === 3000));
  assert.equal(clock.now(), 60000);
});

test('a failed check is a network blip, not a failed payment', async () => {
  const clock = fakeClock();
  let calls = 0;
  const result = await waitUntilPaid(async () => {
    calls++;
    if (calls === 1) throw new Error('offline');
    return true;
  }, clock);
  assert.equal(result, 'paid');
});

test('stops when aborted', async () => {
  const clock = fakeClock();
  const signal = { aborted: false };
  const result = await waitUntilPaid(async () => {
    signal.aborted = true;
    return false;
  }, { ...clock, signal });
  assert.equal(result, 'aborted');
});

test('isPaid and isPayable follow the mobile Bill rules', () => {
  assert.equal(isPaid({ id: 'a', status: 'PAID', totalPaise: 100, amountPaidPaise: 0 }), true);
  assert.equal(isPaid({ id: 'a', status: 'PENDING', totalPaise: 100, amountPaidPaise: 100 }), true);
  assert.equal(isPaid({ id: 'a', status: 'VOID', totalPaise: 100, amountPaidPaise: 100 }), false);
  assert.equal(isPayable({ id: 'a', status: 'PARTIALLY_PAID', totalPaise: 100, amountPaidPaise: 40 }), true);
  assert.equal(isPayable({ id: 'a', status: 'VOID', totalPaise: 100, amountPaidPaise: 0 }), false);
  assert.equal(isPayable({ id: 'a', status: 'CANCELLED', totalPaise: 100, amountPaidPaise: 0 }), false);
  assert.equal(isPayable({ id: 'a', status: 'PENDING', totalPaise: 100, amountPaidPaise: null }), true);
});
