import React, { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { PayToSociety } from '../../components/PayToSociety';
import { Alert } from '../../components/ui/Kit';
import { committeeConfirmed, dues, rupees, type Bill, type Payment, type SocietyPaymentDetails } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { billSubmission, isPayable, MAX_PENDING_PER_BILL, outstandingPaise, shownStatus } from '../../services/utrPayment';
import { StatusPill } from './MyDues';
import { PageHeader, Surface } from '../../components/ui/Design';
import { useMe } from '../../hooks/useMe';

const Row: React.FC<{ label: string; value: React.ReactNode; strong?: boolean }> = ({ label, value, strong }) => (
  <div className={`flex justify-between gap-4 py-2 text-[14px] ${strong ? 'border-t border-[var(--color-border)] mt-2 pt-4' : ''}`}>
    <span className={strong ? 'font-semibold text-[var(--color-text)]' : 'text-[var(--color-text-muted)]'}>{label}</span>
    <span className={`text-right tnum ${strong ? 'text-[24px] font-bold text-[var(--color-text)]' : 'font-medium text-[var(--color-text)]'}`}>{value}</span>
  </div>
);

const longDate = (iso?: string | null) => (iso ? new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '-');

export const BillDetail: React.FC = () => {
  const { billId = '' } = useParams();
  const [bill, setBill] = useState<Bill | null>(null);
  const [payments, setPayments] = useState<Payment[]>([]);
  const [details, setDetails] = useState<SocietyPaymentDetails | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [justSubmitted, setJustSubmitted] = useState(false);
  const me = useMe();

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

  if (loading) return <div className="text-center text-[var(--color-text-muted)] py-10">Loading bill...</div>;

  const submission = billSubmission(billId, payments);
  const waiting = payments.filter((p) => p.status === 'SUBMITTED').length;
  const payable = details?.payablePaise ?? 0;

  return (
    <div className="space-y-5">
      <Link to="/resident/dues" className="inline-flex items-center gap-1 text-sm font-semibold text-[var(--color-action)] hover:underline">
        &larr; Back to My dues
      </Link>
      <PageHeader
        eyebrow="Dues · Resident"
        title={bill && isPayable(bill) ? 'Make payment' : 'Bill details'}
        subtitle={bill && isPayable(bill) ? 'Pay your society directly, then enter the UTR. Your bill updates once the committee confirms it.' : undefined}
      />

      {error && <Alert>{error}</Alert>}
      {justSubmitted && <Alert kind="success">Submitted. Your committee will confirm it.</Alert>}

      {bill && (
        <div className="grid gap-5 lg:grid-cols-2 items-start">
          <div className="space-y-5">
            <Surface i={1}>
              <div className="flex justify-between items-center mb-2">
                <p className="eyebrow">Bill details</p>
                <StatusPill status={shownStatus(bill)} />
              </div>
              {me?.flatLabel && <Row label="Flat" value={me.flatLabel} />}
              {me?.aptCode && <Row label="Apartment code" value={<span className="mono">{me.aptCode}</span>} />}
              <Row label="Period" value={`${new Date(bill.billingMonth).toLocaleDateString('en-IN', { month: 'long', year: 'numeric' })}${bill.description ? ` ${bill.description.toLowerCase()}` : ''}`} />
              <Row label="Base" value={rupees(bill.baseAmountPaise)} />
              {!!bill.lateFeePaise && <Row label="Late fee" value={rupees(bill.lateFeePaise)} />}
              <Row label="Total" value={rupees(bill.totalPaise)} />
              <Row label="Paid so far" value={rupees(bill.amountPaidPaise)} />
              {!!bill.writtenOffPaise && <Row label="Written off" value={rupees(bill.writtenOffPaise)} />}
              <Row label="Due date" value={longDate(bill.dueDate)} />
              <Row label={isPayable(bill) ? 'Total payable' : 'Outstanding'} value={rupees(Math.max(0, outstandingPaise(bill)))} strong />
            </Surface>

            {payments.length > 0 && (
              <Surface i={2}>
                <p className="eyebrow mb-2">Payments for this bill</p>
                <ul className="divide-y divide-[var(--color-border)]">
                  {payments.map((p) => (
                    <li key={p.id} className="py-3 text-sm space-y-1">
                      <div className="flex items-center justify-between gap-3">
                        <span className="font-semibold tnum">{rupees(p.amountPaise)}</span>
                        <StatusPill status={p.status} />
                      </div>
                      <p className="text-[var(--color-text-muted)]">
                        {longDate(p.paymentDate)}
                        {p.referenceId && <> · <span className="mono text-xs">{p.referenceId}</span></>}
                      </p>
                      {p.status === 'FAILED' && p.reviewNote && <p className="text-[var(--color-danger)]">Rejected: {p.reviewNote}</p>}
                      {committeeConfirmed(p) && <p className="text-[var(--color-text-muted)]">{committeeConfirmed(p)}</p>}
                    </li>
                  ))}
                </ul>
              </Surface>
            )}
          </div>

          {isPayable(bill) && details && (
            <Surface i={2}>
              {waiting >= MAX_PENDING_PER_BILL ? (
                <Alert kind="info">
                  {waiting} payments for this bill are waiting for confirmation. You can submit another once your committee has checked them.
                </Alert>
              ) : details.configured && payable === 0 ? (
                <Alert kind="info">The full amount is waiting for your committee to confirm.</Alert>
              ) : (
                <div className="space-y-4">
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
                </div>
              )}
            </Surface>
          )}
        </div>
      )}
    </div>
  );
};
