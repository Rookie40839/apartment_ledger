import React, { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { PayToSociety } from '../../components/PayToSociety';
import { Alert } from '../../components/ui/Kit';
import { committeeConfirmed, dues, monthLabel, rupees, type Bill, type Payment, type SocietyPaymentDetails } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { billSubmission, isPayable, MAX_PENDING_PER_BILL, outstandingPaise } from '../../services/utrPayment';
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
  const [payments, setPayments] = useState<Payment[]>([]);
  const [details, setDetails] = useState<SocietyPaymentDetails | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [justSubmitted, setJustSubmitted] = useState(false);

  const load = useCallback(async () => {
    try {
      const [bills, all] = await Promise.all([dues.bills(), dues.payments()]);
      const found = bills.find((b) => b.id === billId) ?? null;
      const payable = found !== null && isPayable(found);
      // Asked for after the bill, so a bill that is not ours says "not found" and not "forbidden".
      const d = payable ? await dues.paymentDetails(billId) : null;
      setBill(found);
      setPayments(all.filter((p) => p.billId === billId));
      setDetails(d);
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

  const submitted = async () => {
    setJustSubmitted(true);
    await load();
  };

  if (loading) return <div className="text-center text-[var(--color-neutral-500)] py-8">Loading bill...</div>;

  const submission = billSubmission(billId, payments);
  const waiting = payments.filter((p) => p.status === 'SUBMITTED').length;
  const payable = details?.payablePaise ?? 0;

  return (
    <div className="max-w-xl space-y-4">
      <Link to="/resident/dues" className="text-sm font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">
        &larr; Back to My Dues
      </Link>

      {error && <Alert>{error}</Alert>}
      {justSubmitted && <Alert kind="success">Submitted. Your committee will confirm it.</Alert>}

      {bill && (
        <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6 space-y-6">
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
            {!!bill.writtenOffPaise && <Row label="Written off" value={rupees(bill.writtenOffPaise)} />}
            <Row label="Outstanding" value={rupees(Math.max(0, outstandingPaise(bill)))} strong />
            <Row label="Due date" value={bill.dueDate ? new Date(bill.dueDate).toLocaleDateString('en-IN') : '-'} />
          </div>

          {payments.length > 0 && (
            <div>
              <h3 className="text-base font-semibold text-[var(--color-neutral-900)] mb-2">Payments for this bill</h3>
              <ul className="divide-y divide-[var(--color-neutral-100)]">
                {payments.map((p) => (
                  <li key={p.id} className="py-3 text-sm space-y-1">
                    <div className="flex items-center justify-between gap-3">
                      <span className="font-medium">{rupees(p.amountPaise)}</span>
                      <StatusPill status={p.status} />
                    </div>
                    <p className="text-[var(--color-neutral-600)]">
                      {p.paymentDate ? new Date(p.paymentDate).toLocaleDateString('en-IN') : '-'}
                      {p.referenceId && <> · <span className="font-mono text-xs">{p.referenceId}</span></>}
                    </p>
                    {p.status === 'FAILED' && p.reviewNote && <p className="text-[var(--color-danger)]">Rejected: {p.reviewNote}</p>}
                    {committeeConfirmed(p) && <p className="text-[var(--color-neutral-600)]">{committeeConfirmed(p)}</p>}
                  </li>
                ))}
              </ul>
            </div>
          )}

          {isPayable(bill) && details && (
            waiting >= MAX_PENDING_PER_BILL ? (
              <Alert kind="info">
                {waiting} payments for this bill are waiting for confirmation. You can submit another once your committee has checked them.
              </Alert>
            ) : details.configured && payable === 0 ? (
              <Alert kind="info">The full amount is waiting for your committee to confirm.</Alert>
            ) : (
              <>
                {submission?.kind === 'rejected' && (
                  <Alert kind="warning">Rejected: {submission.note}. Check the details and submit again.</Alert>
                )}
                {/* The key starts a fresh form, with the new amount, after each submission. */}
                <PayToSociety
                  key={payments.length}
                  bills={[{ id: bill.id, billingMonth: bill.billingMonth, payablePaise: payable }]}
                  details={details}
                  onSubmitted={submitted}
                />
              </>
            )
          )}
        </div>
      )}
    </div>
  );
};
