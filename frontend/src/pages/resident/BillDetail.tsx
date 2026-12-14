import React, { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { usePayment } from '../../hooks/usePayment';
import { dues, monthLabel, rupees, type Bill } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { isPayable, outstandingPaise } from '../../services/paymentPoll';
import { StatusPill } from './MyDues';

const Row: React.FC<{ label: string; value: React.ReactNode; strong?: boolean }> = ({ label, value, strong }) => (
  <div className="flex justify-between py-2 border-b border-[var(--color-neutral-100)] text-sm">
    <span className="text-[var(--color-neutral-600)]">{label}</span>
    <span className={strong ? 'font-bold text-[var(--color-neutral-900)]' : 'text-[var(--color-neutral-900)]'}>{value}</span>
  </div>
);

export const BillDetail: React.FC = () => {
  const { billId = '' } = useParams();
  const [bill, setBill] = useState<Bill | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    try {
      const bills = await dues.bills();
      const found = bills.find((b) => b.id === billId) ?? null;
      setBill(found);
      setError(found ? '' : 'Bill not found.');
    } catch (e) {
      setError(apiMessage(e, 'Could not load the bill.'));
    } finally {
      setLoading(false);
    }
  }, [billId]);

  useEffect(() => {
    load();
  }, [load]);

  const { state, pay, refresh, reset, checkoutLoading, checkoutScriptError } = usePayment(load);
  const phase = state.billId === billId || state.phase === 'idle' ? state.phase : 'idle';

  if (loading) return <div className="text-center text-[var(--color-neutral-500)] py-8">Loading bill...</div>;

  return (
    <div className="max-w-xl space-y-4">
      <Link to="/resident/dues" className="text-sm font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">
        &larr; Back to My Dues
      </Link>

      {error && <div className="p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">{error}</div>}

      {bill && (
        <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Bill for {monthLabel(bill.billingMonth)}</h2>
            <StatusPill status={bill.status} />
          </div>

          <div>
            {bill.description && <Row label="Description" value={bill.description} />}
            <Row label="Maintenance" value={rupees(bill.baseAmountPaise)} />
            {!!bill.lateFeePaise && <Row label="Late fee" value={rupees(bill.lateFeePaise)} />}
            <Row label="Total" value={rupees(bill.totalPaise)} />
            <Row label="Paid so far" value={rupees(bill.amountPaidPaise)} />
            <Row label="Outstanding" value={rupees(Math.max(0, outstandingPaise(bill)))} strong />
            <Row label="Due date" value={bill.dueDate ? new Date(bill.dueDate).toLocaleDateString('en-IN') : '-'} />
          </div>

          {phase === 'pending' && (
            <div className="p-4 bg-yellow-50 border border-yellow-200 rounded-lg text-yellow-800 text-sm space-y-2" role="status">
              <p className="font-medium">Payment received by the bank. Waiting for confirmation...</p>
              <p>This usually takes a few seconds. If it takes longer, your payment is safe: the bill updates when the confirmation arrives.</p>
              <Button size="sm" variant="secondary" onClick={refresh}>Check again</Button>
            </div>
          )}

          {phase === 'paid' && (
            <div className="p-4 bg-green-50 border border-green-200 rounded-lg text-green-800 text-sm" role="status">
              Payment confirmed. Your receipt is under My Dues &rarr; Payments.
            </div>
          )}

          {phase === 'failed' && state.error && (
            <div className="p-4 bg-red-50 border border-red-200 rounded-lg text-red-800 text-sm">{state.error}</div>
          )}

          {checkoutScriptError && (
            <div className="p-4 bg-red-50 border border-red-200 rounded-lg text-red-800 text-sm">
              The payment window could not load. Check your connection and reload the page.
            </div>
          )}

          {isPayable(bill) && phase !== 'pending' && phase !== 'paid' && (
            <Button
              className="w-full"
              size="lg"
              isLoading={phase === 'creatingOrder' || phase === 'checkout'}
              disabled={checkoutLoading || !!checkoutScriptError}
              onClick={() => {
                if (phase === 'failed') reset();
                pay(bill.id);
              }}
            >
              {phase === 'failed' ? 'Try again' : `Pay ${rupees(outstandingPaise(bill))}`}
            </Button>
          )}
        </div>
      )}
    </div>
  );
};
