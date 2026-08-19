import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';

export const AccountingReports: React.FC = () => {
  const { societyId, token } = useAuth();
  
  const [trialBalance, setTrialBalance] = useState<any>(null);
  const [defaulters, setDefaulters] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    const fetchReports = async () => {
      try {
        const headers = { 'Authorization': `Bearer ${token}` };
        
        // Fetch Trial Balance
        const tbRes = await fetch(`/api/admin/accounting/ledger/${societyId}/trial-balance`, { headers });
        if (!tbRes.ok) throw new Error('Failed to fetch Trial Balance');
        const tbData = await tbRes.json();
        
        // Fetch Defaulters
        const defRes = await fetch(`/api/admin/accounting/reports/defaulters/${societyId}`, { headers });
        if (!defRes.ok) throw new Error('Failed to fetch Defaulters Report');
        const defData = await defRes.json();

        setTrialBalance(tbData);
        setDefaulters(defData);
      } catch (err: any) {
        setError(err.message);
      } finally {
        setLoading(false);
      }
    };

    if (societyId) {
      fetchReports();
    }
  }, [societyId]);

  if (loading) {
    return <div className="text-center text-[var(--color-neutral-500)] py-8">Loading Reports...</div>;
  }

  if (error) {
    return (
      <div className="p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
        {error}
      </div>
    );
  }

  return (
    <div className="space-y-6">
      
      {/* Trial Balance Section */}
      <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
        <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
          <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Trial Balance</h2>
          <span className={`px-3 py-1 rounded-full text-xs font-semibold ${trialBalance?.balanced ? 'bg-green-100 text-green-800' : 'bg-red-100 text-red-800'}`}>
            {trialBalance?.balanced ? 'BALANCED' : 'IMBALANCED'}
          </span>
        </div>
        <div className="p-6">
          <div className="grid grid-cols-2 gap-8">
            <div>
              <h3 className="font-semibold text-[var(--color-neutral-700)] mb-3 border-b pb-2">Debits</h3>
              <ul className="space-y-2 text-sm">
                {Object.entries(trialBalance?.debitBalances || {}).map(([acc, amt]: any) => (
                  <li key={acc} className="flex justify-between">
                    <span>{acc}</span>
                    <span className="font-medium">₹{(amt / 100).toFixed(2)}</span>
                  </li>
                ))}
                <li className="flex justify-between font-bold pt-2 border-t mt-2">
                  <span>Total Debit</span>
                  <span>₹{(trialBalance?.totalDebitPaise / 100).toFixed(2)}</span>
                </li>
              </ul>
            </div>
            
            <div>
              <h3 className="font-semibold text-[var(--color-neutral-700)] mb-3 border-b pb-2">Credits</h3>
              <ul className="space-y-2 text-sm">
                {Object.entries(trialBalance?.creditBalances || {}).map(([acc, amt]: any) => (
                  <li key={acc} className="flex justify-between">
                    <span>{acc}</span>
                    <span className="font-medium">₹{(amt / 100).toFixed(2)}</span>
                  </li>
                ))}
                <li className="flex justify-between font-bold pt-2 border-t mt-2">
                  <span>Total Credit</span>
                  <span>₹{(trialBalance?.totalCreditPaise / 100).toFixed(2)}</span>
                </li>
              </ul>
            </div>
          </div>
          
          {!trialBalance?.balanced && (
            <div className="mt-6 p-4 bg-red-50 text-red-700 rounded border border-red-200 font-medium text-center">
              WARNING: Difference of ₹{(trialBalance?.differencePaise / 100).toFixed(2)} detected. Ledger is imbalanced!
            </div>
          )}
        </div>
      </div>

      {/* Defaulters Report Section */}
      <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
        <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
          <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Defaulters Report</h2>
          <span className="text-sm text-[var(--color-neutral-600)]">{defaulters.length} Unpaid Bills</span>
        </div>
        <div className="p-6">
          {defaulters.length === 0 ? (
            <div className="text-center text-[var(--color-neutral-500)] py-4">No defaulters found! Excellent collection rate.</div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                    <th className="pb-3 font-medium">Apt Code</th>
                    <th className="pb-3 font-medium">Billing Month</th>
                    <th className="pb-3 font-medium">Amount Due</th>
                    <th className="pb-3 font-medium">Due Date</th>
                    <th className="pb-3 font-medium">Status</th>
                  </tr>
                </thead>
                <tbody className="text-sm">
                  {defaulters.map((def, idx) => (
                    <tr key={idx} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)]">
                      <td className="py-3 font-medium text-[var(--color-neutral-900)]">{def.aptCode}</td>
                      <td className="py-3 text-[var(--color-neutral-600)]">{def.billingMonth}</td>
                      <td className="py-3 font-bold text-red-600">₹{(def.amountDuePaise / 100).toFixed(2)}</td>
                      <td className="py-3 text-[var(--color-neutral-600)]">{new Date(def.dueDate).toLocaleDateString()}</td>
                      <td className="py-3">
                        <span className={`px-2 py-1 text-xs font-medium rounded-full ${
                          def.status === 'OVERDUE' ? 'bg-red-100 text-red-700' : 'bg-yellow-100 text-yellow-700'
                        }`}>
                          {def.status}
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
      
    </div>
  );
};
