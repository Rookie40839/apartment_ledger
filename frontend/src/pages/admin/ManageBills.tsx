import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';

export const ManageBills: React.FC = () => {
  const { societyId, token } = useAuth();
  const [bills, setBills] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const fetchBills = async () => {
    try {
      const response = await fetch(`/api/admin/accounting/bills/${societyId}`, {
        headers: {
          'Authorization': `Bearer ${token}`
        }
      });
      if (!response.ok) throw new Error('Failed to fetch bills');
      const data = await response.json();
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
