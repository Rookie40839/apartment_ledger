import React, { useState, useEffect } from 'react';
import { Button } from '../../components/ui/Button';
import { ReasonDialog } from '../../components/ui/Kit';
import { useAuth } from '../../contexts/AuthContext';
import { orThrowMessage } from '../../hooks/useLoad';
import api from '../../services/api';
import { canWriteAccounts } from '../../services/permissions';

export const ManageBills: React.FC = () => {
  const { societyId, role } = useAuth();
  const write = canWriteAccounts(role);
  const [action, setAction] = useState<{ kind: 'void' | 'waive'; bill: any } | null>(null);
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
          title={action?.kind === 'void' ? `Void bill for ${action?.bill.aptCode}` : `Waive late fee for ${action?.bill.aptCode}`}
          confirmText={action?.kind === 'void' ? 'Void bill' : 'Waive late fee'}
          danger={action?.kind === 'void'}
          onClose={() => setAction(null)}
          onConfirm={async (reason) => {
            const id = action!.bill.id;
            const path = action!.kind === 'void' ? 'void' : 'waive-late-fee';
            await orThrowMessage(api.post(`/admin/accounting/bills/${id}/${path}`, null, { params: { reason } }));
            setNotice(action!.kind === 'void' ? 'Bill voided.' : 'Late fee waived.');
            await fetchBills();
          }}
        />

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
                        'bg-red-100 text-red-700'
                      }`}>
                        {bill.status}
                      </span>
                    </td>
                    {write && (
                      <td className="py-3 text-right whitespace-nowrap space-x-2">
                        {(bill.lateFeePaise ?? 0) > 0 && bill.status !== 'VOID' && (
                          <Button size="sm" variant="secondary" onClick={() => setAction({ kind: 'waive', bill })}>Waive late fee</Button>
                        )}
                        {bill.status !== 'VOID' && bill.status !== 'PAID' && (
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
