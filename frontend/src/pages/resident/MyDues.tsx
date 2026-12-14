import React, { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { dues, monthLabel, rupees, saveBlob, type Bill, type LedgerEntry, type Payment } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { isPayable, outstandingPaise } from '../../services/paymentPoll';

type Tab = 'bills' | 'payments' | 'statement';

const statusClass = (status: string) =>
  status === 'PAID' || status === 'CONFIRMED'
    ? 'bg-green-100 text-green-700'
    : status === 'PENDING' || status === 'PARTIALLY_PAID'
      ? 'bg-yellow-100 text-yellow-700'
      : status === 'VOID' || status === 'CANCELLED'
        ? 'bg-[var(--color-neutral-100)] text-[var(--color-neutral-600)]'
        : 'bg-red-100 text-red-700';

export const StatusPill: React.FC<{ status: string }> = ({ status }) => (
  <span className={`px-2 py-1 text-xs font-medium rounded-full ${statusClass(status)}`}>{status.replace('_', ' ')}</span>
);

const fmtDate = (iso?: string | null) => (iso ? new Date(iso).toLocaleDateString('en-IN') : '-');

export const MyDues: React.FC = () => {
  const [tab, setTab] = useState<Tab>('bills');
  const [bills, setBills] = useState<Bill[]>([]);
  const [payments, setPayments] = useState<Payment[] | null>(null);
  const [ledger, setLedger] = useState<LedgerEntry[] | null>(null);
  const [credit, setCredit] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError('');
    try {
      const [b, c] = await Promise.all([dues.bills(), dues.advancePaise().catch(() => 0)]);
      setBills(b);
      setCredit(c);
    } catch (e) {
      setError(apiMessage(e, 'Could not load your bills.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    if (tab === 'payments' && payments === null) {
      dues.payments().then(setPayments).catch((e) => setError(apiMessage(e, 'Could not load your payments.')));
    }
    if (tab === 'statement' && ledger === null) {
      dues.ledger().then(setLedger).catch((e) => setError(apiMessage(e, 'Could not load your statement.')));
    }
  }, [tab, payments, ledger]);

  const download = async (key: string, fetchPdf: () => Promise<Blob>, fileName: string) => {
    setBusy(key);
    setError('');
    try {
      saveBlob(await fetchPdf(), fileName);
    } catch (e) {
      setError(apiMessage(e, 'Could not download the PDF.'));
    } finally {
      setBusy(null);
    }
  };

  const totalDue = bills.filter(isPayable).reduce((sum, b) => sum + outstandingPaise(b), 0);

  const tabClass = (t: Tab) =>
    `px-4 py-2 text-sm font-medium rounded-md transition-all ${
      tab === t ? 'bg-white text-[var(--color-primary-600)] shadow-sm' : 'text-[var(--color-neutral-500)] hover:text-[var(--color-neutral-700)]'
    }`;

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">My Dues</h2>
      </div>

      <div className="p-6 space-y-6">
        {error && <div className="p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">{error}</div>}

        <div className="grid gap-4 sm:grid-cols-2">
          <div className="bg-blue-50 border border-blue-200 p-5 rounded-xl">
            <h3 className="text-blue-800 font-medium mb-1">Total outstanding</h3>
            <p className="text-3xl font-bold text-blue-900">{rupees(totalDue)}</p>
            <p className="text-sm text-blue-700 mt-1">Open a bill to pay it.</p>
          </div>
          <div className="bg-green-50 border border-green-200 p-5 rounded-xl">
            <h3 className="text-green-800 font-medium mb-1">Credit with the society</h3>
            <p className="text-3xl font-bold text-green-900">{rupees(credit)}</p>
            <p className="text-sm text-green-700 mt-1">Used automatically on your next bills.</p>
          </div>
        </div>

        <div className="flex p-1 bg-[var(--color-neutral-100)] rounded-lg w-fit">
          <button className={tabClass('bills')} onClick={() => setTab('bills')}>Bills</button>
          <button className={tabClass('payments')} onClick={() => setTab('payments')}>Payments</button>
          <button className={tabClass('statement')} onClick={() => setTab('statement')}>Statement</button>
        </div>

        {tab === 'bills' &&
          (loading ? (
            <div className="text-center text-[var(--color-neutral-500)] py-8">Loading bills...</div>
          ) : bills.length === 0 ? (
            <div className="text-center text-[var(--color-neutral-500)] py-8">No bills yet.</div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                    <th className="pb-3 font-medium">Month</th>
                    <th className="pb-3 font-medium">Total</th>
                    <th className="pb-3 font-medium">Outstanding</th>
                    <th className="pb-3 font-medium">Status</th>
                    <th className="pb-3 font-medium">Due date</th>
                    <th className="pb-3 font-medium"></th>
                  </tr>
                </thead>
                <tbody className="text-sm">
                  {bills.map((bill) => (
                    <tr key={bill.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)]">
                      <td className="py-3 font-medium text-[var(--color-neutral-900)]">{monthLabel(bill.billingMonth)}</td>
                      <td className="py-3">{rupees(bill.totalPaise)}</td>
                      <td className="py-3">{isPayable(bill) ? rupees(outstandingPaise(bill)) : '-'}</td>
                      <td className="py-3"><StatusPill status={bill.status} /></td>
                      <td className="py-3 text-[var(--color-neutral-600)]">{fmtDate(bill.dueDate)}</td>
                      <td className="py-3 text-right">
                        <Link to={`/resident/dues/${bill.id}`} className="font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">
                          {isPayable(bill) ? 'View and pay' : 'View'}
                        </Link>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ))}

        {tab === 'payments' &&
          (payments === null ? (
            <div className="text-center text-[var(--color-neutral-500)] py-8">Loading payments...</div>
          ) : payments.length === 0 ? (
            <div className="text-center text-[var(--color-neutral-500)] py-8">No payments yet.</div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                    <th className="pb-3 font-medium">Date</th>
                    <th className="pb-3 font-medium">Amount</th>
                    <th className="pb-3 font-medium">Method</th>
                    <th className="pb-3 font-medium">Reference</th>
                    <th className="pb-3 font-medium">Status</th>
                    <th className="pb-3 font-medium"></th>
                  </tr>
                </thead>
                <tbody className="text-sm">
                  {payments.map((p) => (
                    <tr key={p.id} className="border-b border-[var(--color-neutral-100)]">
                      <td className="py-3">{fmtDate(p.paymentDate)}</td>
                      <td className="py-3 font-medium">{rupees(p.amountPaise)}</td>
                      <td className="py-3 text-[var(--color-neutral-600)]">{p.paymentMethod ?? '-'}</td>
                      <td className="py-3 text-[var(--color-neutral-600)] font-mono text-xs">{p.referenceId ?? '-'}</td>
                      <td className="py-3"><StatusPill status={p.status} /></td>
                      <td className="py-3 text-right">
                        {p.status === 'CONFIRMED' && (
                          <Button
                            size="sm"
                            variant="secondary"
                            isLoading={busy === p.id}
                            onClick={() => download(p.id, () => dues.receiptPdf(p.id), `receipt-${p.id}.pdf`)}
                          >
                            Receipt PDF
                          </Button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ))}

        {tab === 'statement' && (
          <div className="space-y-4">
            <div className="flex justify-end">
              <Button
                size="sm"
                variant="secondary"
                isLoading={busy === 'ledger'}
                onClick={() => download('ledger', dues.ledgerPdf, 'statement.pdf')}
              >
                Download statement PDF
              </Button>
            </div>
            {ledger === null ? (
              <div className="text-center text-[var(--color-neutral-500)] py-8">Loading statement...</div>
            ) : ledger.length === 0 ? (
              <div className="text-center text-[var(--color-neutral-500)] py-8">No entries yet.</div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse">
                  <thead>
                    <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                      <th className="pb-3 font-medium">Date</th>
                      <th className="pb-3 font-medium">Description</th>
                      <th className="pb-3 font-medium text-right">Charged</th>
                      <th className="pb-3 font-medium text-right">Paid</th>
                      <th className="pb-3 font-medium text-right">Balance</th>
                    </tr>
                  </thead>
                  <tbody className="text-sm">
                    {ledger.map((e, i) => (
                      <tr key={i} className="border-b border-[var(--color-neutral-100)]">
                        <td className="py-3">{fmtDate(e.date)}</td>
                        <td className="py-3">{e.description}</td>
                        <td className="py-3 text-right">{e.debitPaise ? rupees(e.debitPaise) : ''}</td>
                        <td className="py-3 text-right">{e.creditPaise ? rupees(e.creditPaise) : ''}</td>
                        <td className="py-3 text-right font-medium">{rupees(e.runningBalancePaise)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};
