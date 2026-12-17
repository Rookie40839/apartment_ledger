import React, { useState, useEffect } from 'react';
import { Button } from '../../components/ui/Button';
import { Field, ReasonDialog } from '../../components/ui/Kit';
import { inputCls } from '../../components/ui/styles';
import { useAuth } from '../../contexts/AuthContext';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import type { components } from '../../api/types';
import { rupees } from '../../services/dues';
import { toPaise } from '../../services/money';
import { canWriteAccounts, canWriteOff } from '../../services/permissions';
import { isPayable, outstandingPaise, paiseToInput } from '../../services/utrPayment';

type WriteOff = components['schemas']['BillWriteOffDto'];
type Kind = 'void' | 'waive' | 'writeOff' | 'reverse';

const ACTIONS: Record<Kind, { title: string; button: string; path: string; done: string; danger?: boolean }> = {
  void: { title: 'Void bill for', button: 'Void bill', path: 'void', done: 'Bill voided.', danger: true },
  waive: { title: 'Waive late fee for', button: 'Waive late fee', path: 'waive-late-fee', done: 'Late fee waived.' },
  writeOff: { title: 'Write off dues of', button: 'Write off', path: 'write-off', done: 'Dues written off.', danger: true },
  reverse: { title: 'Undo the write-off for', button: 'Undo write-off', path: 'write-off/reverse', done: 'Write-off undone. The bill is due again.' },
};

export const ManageBills: React.FC = () => {
  const { societyId, role } = useAuth();
  const write = canWriteAccounts(role);
  const [action, setAction] = useState<{ kind: Kind; bill: any } | null>(null);
  const [amount, setAmount] = useState('');
  const writeOff = canWriteOff(role);
  const writeOffs = useLoad(async () => (await api.get<WriteOff[]>('/admin/accounting/write-offs')).data);
  const [notice, setNotice] = useState('');
  const [bills, setBills] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const fetchBills = async () => {
    try {
      const data = (await api.get('/admin/accounting/bills').catch(() => {
        throw new Error('Failed to fetch bills');
      })).data;
      setBills(data);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (societyId) {
      fetchBills();
    }
  }, [societyId]);

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Manage Bills</h2>
      </div>

      <div className="p-6">
        {error && (
          <div className="mb-6 p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
            {error}
          </div>
        )}

        {notice && (
          <div className="mb-6 p-4 bg-green-50 text-green-800 border border-green-200 rounded-lg" role="status">{notice}</div>
        )}
        <ReasonDialog
          open={!!action}
          title={action ? `${ACTIONS[action.kind].title} ${action.bill.aptCode}` : ''}
          confirmText={action ? ACTIONS[action.kind].button : ''}
          danger={!!action && ACTIONS[action.kind].danger}
          onClose={() => setAction(null)}
          onConfirm={async (reason) => {
            const { kind, bill } = action!;
            const url = `/admin/accounting/bills/${bill.id}/${ACTIONS[kind].path}`;
            if (kind === 'writeOff') {
              const amountPaise = toPaise(amount);
              if (!amountPaise || amountPaise > outstandingPaise(bill)) {
                throw new Error(`Enter an amount up to ${rupees(outstandingPaise(bill))}.`);
              }
              await orThrowMessage(api.post(url, { amountPaise, reason }));
            } else if (kind === 'reverse') {
              await orThrowMessage(api.post(url, { reason }));
            } else {
              await orThrowMessage(api.post(url, null, { params: { reason } }));
            }
            setNotice(ACTIONS[kind].done);
            await Promise.all([fetchBills(), writeOffs.reload()]);
          }}
        >
          {action?.kind === 'writeOff' && (
            <>
              <p className="text-sm text-[var(--color-neutral-600)]">
                The flat no longer owes this amount, and it counts as an expense of the society. Residents see the amount, not the reason.
              </p>
              <Field label="Amount (₹)" hint={`The bill still owes ${rupees(outstandingPaise(action.bill))}`}>
                <input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
              </Field>
            </>
          )}
        </ReasonDialog>

        {loading ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading bills...</div>
        ) : bills.length === 0 ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">No bills found.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                  <th className="pb-3 font-medium">Apt Code</th>
                  <th className="pb-3 font-medium">Billing Month</th>
                  <th className="pb-3 font-medium">Total</th>
                  <th className="pb-3 font-medium">Paid</th>
                  <th className="pb-3 font-medium">Status</th>
                  {write && <th className="pb-3 font-medium" />}
                </tr>
              </thead>
              <tbody className="text-sm">
                {bills.map((bill) => (
                  <tr key={bill.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)]">
                    <td className="py-3 font-medium text-[var(--color-neutral-900)]">{bill.aptCode}</td>
                    <td className="py-3 text-[var(--color-neutral-600)]">{new Date(bill.billingMonth).toLocaleDateString(undefined, { year: 'numeric', month: 'short' })}</td>
                    <td className="py-3 text-[var(--color-neutral-900)]">₹{(bill.totalPaise / 100).toFixed(2)}</td>
                    <td className="py-3 text-[var(--color-neutral-600)]">₹{(bill.amountPaidPaise / 100).toFixed(2)}</td>
                    <td className="py-3">
                      <span className={`px-2 py-1 text-xs font-medium rounded-full ${
                        bill.status === 'PAID' ? 'bg-green-100 text-green-700' :
                        bill.status === 'PENDING' ? 'bg-yellow-100 text-yellow-700' :
                        bill.status === 'WRITTEN_OFF' ? 'bg-gray-100 text-gray-700' :
                        'bg-red-100 text-red-700'
                      }`}>
                        {bill.status.replace('_', ' ')}
                      </span>
                      {(bill.writtenOffPaise ?? 0) > 0 && (
                        <div className="mt-1 text-xs text-[var(--color-neutral-600)]">
                          <p>Written off {rupees(bill.writtenOffPaise)}</p>
                          {(writeOffs.data ?? []).filter((w) => w.billId === bill.id && !w.reversedAt).map((w) => (
                            <p key={w.id}>{rupees(w.amountPaise)} by {w.writtenOffBy}: {w.reason}</p>
                          ))}
                        </div>
                      )}
                    </td>
                    {write && (
                      <td className="py-3 text-right whitespace-nowrap space-x-2">
                        {writeOff && isPayable(bill) && (
                          <Button size="sm" variant="secondary" onClick={() => {
                            setAmount(paiseToInput(outstandingPaise(bill)));
                            setAction({ kind: 'writeOff', bill });
                          }}>Write off</Button>
                        )}
                        {writeOff && (bill.writtenOffPaise ?? 0) > 0 && (
                          <Button size="sm" variant="secondary" onClick={() => setAction({ kind: 'reverse', bill })}>Undo write-off</Button>
                        )}
                        {(bill.lateFeePaise ?? 0) > 0 && bill.status !== 'VOID' && !bill.writtenOffPaise && (
                          <Button size="sm" variant="secondary" onClick={() => setAction({ kind: 'waive', bill })}>Waive late fee</Button>
                        )}
                        {bill.status !== 'VOID' && bill.status !== 'PAID' && !bill.writtenOffPaise && (
                          <Button size="sm" variant="danger" onClick={() => setAction({ kind: 'void', bill })}>Void</Button>
                        )}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
