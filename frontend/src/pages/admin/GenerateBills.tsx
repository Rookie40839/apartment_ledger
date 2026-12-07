import React, { useState } from 'react';
import { useAuth } from '../../contexts/AuthContext';

export const GenerateBills: React.FC = () => {
  const { societyId, token } = useAuth();
  const [billingMonth, setBillingMonth] = useState('');
  const [description, setDescription] = useState('Monthly Maintenance Bill');
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const handleGenerate = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setMessage('');
    setError('');

    try {
      const response = await fetch('/api/v1/admin/accounting/bills/generate', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${token}`
        },
        body: JSON.stringify({
          societyId,
          billingMonth: `${billingMonth}-01`,
          description
        })
      });

      if (!response.ok) {
        throw new Error('Failed to generate bills');
      }

      const data = await response.json();
      setMessage(`Successfully generated ${data.created} bills (${data.skippedExisting} skipped) for ${billingMonth}.`);
    } catch (err: any) {
      setError(err.message || 'An error occurred while generating bills.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Generate Maintenance Bills</h2>
      </div>

      <div className="p-6">
        {message && (
          <div className="mb-6 p-4 bg-green-50 text-green-800 border border-green-200 rounded-lg">
            {message}
          </div>
        )}
        {error && (
          <div className="mb-6 p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
            {error}
          </div>
        )}

        <form onSubmit={handleGenerate} className="max-w-md space-y-4">
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">
              Billing Month (YYYY-MM)
            </label>
            <input
              type="month"
              required
              value={billingMonth}
              onChange={(e) => setBillingMonth(e.target.value)}
              className="w-full px-4 py-2 bg-[var(--color-neutral-50)] border border-[var(--color-neutral-300)] rounded-lg focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent outline-none transition-all"
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">
              Description
            </label>
            <input
              type="text"
              required
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              className="w-full px-4 py-2 bg-[var(--color-neutral-50)] border border-[var(--color-neutral-300)] rounded-lg focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent outline-none transition-all"
            />
          </div>
          
          <button
            type="submit"
            disabled={loading}
            className="w-full bg-[var(--color-primary-600)] hover:bg-[var(--color-primary-700)] text-white font-medium py-2 px-4 rounded-lg transition-colors focus:ring-4 focus:ring-[var(--color-primary-100)] disabled:opacity-50"
          >
            {loading ? 'Generating...' : 'Generate Bills'}
          </button>
        </form>
      </div>
    </div>
  );
};
