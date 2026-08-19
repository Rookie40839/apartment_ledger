import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';

export const SocietyLedger: React.FC = () => {
  const { societyId, token } = useAuth();
  const [trialBalance, setTrialBalance] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    const fetchTrialBalance = async () => {
      try {
        const response = await fetch(`/api/admin/accounting/ledger/${societyId}/trial-balance`, {
          headers: {
            'Authorization': `Bearer ${token}`
          }
        });
        if (!response.ok) throw new Error('Failed to fetch trial balance');
        const data = await response.json();
        setTrialBalance(data);
      } catch (err: any) {
        setError(err.message);
      } finally {
        setLoading(false);
      }
    };

    if (societyId) {
      fetchTrialBalance();
    }
  }, [societyId]);

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Society Trial Balance</h2>
      </div>

      <div className="p-6">
        {error && (
          <div className="mb-6 p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
            {error}
          </div>
        )}

        {loading ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading ledger...</div>
        ) : trialBalance ? (
          <div className="space-y-6">
            <div className="grid grid-cols-2 gap-4">
              <div className="bg-[var(--color-neutral-50)] p-4 rounded-lg border border-[var(--color-neutral-200)]">
                <h3 className="text-sm font-medium text-[var(--color-neutral-500)]">Total Debits</h3>
                <p className="text-2xl font-bold text-red-600">₹{(trialBalance.totalDebits / 100).toFixed(2)}</p>
              </div>
              <div className="bg-[var(--color-neutral-50)] p-4 rounded-lg border border-[var(--color-neutral-200)]">
                <h3 className="text-sm font-medium text-[var(--color-neutral-500)]">Total Credits</h3>
                <p className="text-2xl font-bold text-green-600">₹{(trialBalance.totalCredits / 100).toFixed(2)}</p>
              </div>
            </div>

            <div className="border border-[var(--color-neutral-200)] rounded-lg overflow-hidden">
              <table className="w-full text-left border-collapse">
                <thead className="bg-[var(--color-neutral-50)]">
                  <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                    <th className="px-4 py-3 font-medium">Account Name</th>
                    <th className="px-4 py-3 font-medium text-right">Balance (INR)</th>
                  </tr>
                </thead>
                <tbody className="text-sm">
                  {Object.entries(trialBalance.accountBalancesPaise).map(([account, balance]: any) => (
                    <tr key={account} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)]">
                      <td className="px-4 py-3 font-medium text-[var(--color-neutral-900)]">{account}</td>
                      <td className={`px-4 py-3 text-right font-medium ${balance >= 0 ? 'text-red-600' : 'text-green-600'}`}>
                        {balance >= 0 ? '+' : '-'} ₹{Math.abs(balance / 100).toFixed(2)}
                      </td>
                    </tr>
                  ))}
                  {Object.keys(trialBalance.accountBalancesPaise).length === 0 && (
                    <tr>
                      <td colSpan={2} className="px-4 py-8 text-center text-[var(--color-neutral-500)]">No ledger entries found.</td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        ) : null}
      </div>
    </div>
  );
};
