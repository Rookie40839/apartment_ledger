import React, { useState, useEffect } from 'react';
import { PageHeader, StatTile } from '../../components/ui/Design';
import { CountUp } from '../../components/ui/motion';

const exactRupees = (paise: number) => `₹${(Math.abs(paise) / 100).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
const accountLabel = (a: string) => a.charAt(0) + a.slice(1).toLowerCase().replace(/_/g, ' ');
import { useAuth } from '../../contexts/AuthContext';
import api from '../../services/api';

export const SocietyLedger: React.FC = () => {
  const { societyId } = useAuth();
  const [trialBalance, setTrialBalance] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    const fetchTrialBalance = async () => {
      try {
        const data = (await api.get('/admin/accounting/ledger/trial-balance').catch(() => {
          throw new Error('Failed to fetch trial balance');
        })).data;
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
    <div className="space-y-5">
      <PageHeader eyebrow="Accounts · Admin" title="Ledger" subtitle="Society double-entry ledger: every account and its balance." />
    <div className="card al-enter overflow-hidden">
      <div className="px-5 pt-5 pb-1 flex justify-between items-center gap-3">
        <h2 className="text-[16px] font-bold text-[var(--color-text)]">Trial balance</h2>
      </div>

      <div className="p-6">
        {error && (
          <div className="mb-6 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
            {error}
          </div>
        )}

        {loading ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading ledger...</div>
        ) : trialBalance ? (
          <div className="space-y-6">
            <div className="grid grid-cols-2 gap-4">
              <StatTile i={0} label="Total debits" value={<CountUp value={trialBalance.totalDebits} format={exactRupees} />} />
              <StatTile i={1} label="Total credits" tone="green" value={<CountUp value={trialBalance.totalCredits} format={exactRupees} />}
                caption={trialBalance.totalDebits === trialBalance.totalCredits ? 'Balanced' : 'Debits and credits do not match'} />
            </div>

            <div className="border border-[var(--color-neutral-200)] rounded-lg overflow-hidden">
              <table className="w-full text-left border-collapse">
                <thead className="border-b border-[var(--color-neutral-200)]">
                  <tr className="border-b border-[var(--color-neutral-200)] text-[var(--color-neutral-500)] font-mono text-[11px] uppercase tracking-wider">
                    <th className="px-4 py-3 font-medium">Account</th>
                    <th className="px-4 py-3 font-medium text-right">Balance (INR)</th>
                  </tr>
                </thead>
                <tbody className="text-sm">
                  {Object.entries(trialBalance.accountBalancesPaise).map(([account, balance]: any) => (
                    <tr key={account} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-page)]/60">
                      <td className="px-4 py-3 font-medium text-[var(--color-neutral-900)]">{accountLabel(account)}</td>
                      <td className={`px-4 py-3 text-right font-medium tnum ${balance >= 0 ? 'text-[var(--color-text)]' : 'text-[var(--color-action)]'}`}>
                        {balance >= 0 ? '+' : '-'} {exactRupees(balance)}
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
    </div>
  );
};
