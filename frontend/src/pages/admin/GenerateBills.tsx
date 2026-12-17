import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Alert } from '../../components/ui/Kit';
import { useAuth } from '../../contexts/AuthContext';
import { useLoad } from '../../hooks/useLoad';
import type { components } from '../../api/types';
import { Button } from '../../components/ui/Button';
import api from '../../services/api';
import { billableRange } from '../../services/billingMonths';
import { apiCode, apiMessage } from '../../services/errors';
import { billsBlocked, PAYMENT_DETAILS_LINK, type PaymentDetails } from '../../services/paymentDetails';
import { canEditPaymentDetails } from '../../services/permissions';

export const GenerateBills: React.FC = () => {
  const { societyId, role } = useAuth();
  const details = useLoad(async () => (await api.get<PaymentDetails>('/admin/settings/payment-details')).data);
  const blocked = billsBlocked(details.data);
  const [billingMonth, setBillingMonth] = useState('');
  const [description, setDescription] = useState('Monthly Maintenance Bill');
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [pastDue, setPastDue] = useState(''); // the server's question before making bills that are already due
  const { min, max } = billableRange();

  const generate = async (confirmPastDue: boolean) => {
    setLoading(true);
    setMessage('');
    setError('');
    setPastDue('');

    try {
      const response = await api.post<components['schemas']['GenerateBillsResponse']>('/admin/accounting/bills/generate', {
        societyId,
        billingMonth: `${billingMonth}-01`,
        description,
        confirmPastDue,
      });

      const data = response.data;
      const had = (data.skipped ?? []).map((s) => s.flat).join(', ');
      setMessage(`Generated ${data.created} bills for ${billingMonth}.${had ? ` Already billed: ${had}.` : ''}`);
    } catch (err) {
      if (apiCode(err) === 'PAYMENT_DETAILS_MISSING') await details.reload(); // shows the notice with the link
      else if (apiCode(err) === 'BILLS_PAST_DUE') setPastDue(apiMessage(err, 'The due date has already passed.'));
      else setError(apiMessage(err, 'Could not generate the bills.'));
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
        {blocked && (
          <div className="mb-6">
            <Alert kind="warning">
              Residents could not pay these bills yet: your society has not saved a UPI ID or bank account.{' '}
              {canEditPaymentDetails(role)
                ? <Link to={PAYMENT_DETAILS_LINK} className="font-semibold underline">Add payment details</Link>
                : 'Ask a society admin to add one in Settings > Payment details.'}
            </Alert>
          </div>
        )}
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

        {pastDue && (
          <div className="mb-6">
            <Alert kind="warning">
              <p>{pastDue}</p>
              <div className="mt-3 flex gap-2">
                <Button size="sm" isLoading={loading} onClick={() => generate(true)}>Make them anyway</Button>
                <Button size="sm" variant="ghost" onClick={() => setPastDue('')}>Cancel</Button>
              </div>
            </Alert>
          </div>
        )}

        <form onSubmit={(e) => { e.preventDefault(); void generate(false); }} className="max-w-md space-y-4">
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">
              Billing Month (YYYY-MM)
            </label>
            <input
              type="month"
              required
              min={min}
              max={max}
              value={billingMonth}
              onChange={(e) => { setBillingMonth(e.target.value); setPastDue(''); }}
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
            disabled={loading || blocked}
            className="w-full bg-[var(--color-primary-600)] hover:bg-[var(--color-primary-700)] text-white font-medium py-2 px-4 rounded-lg transition-colors focus:ring-4 focus:ring-[var(--color-primary-100)] disabled:opacity-50"
          >
            {loading ? 'Generating...' : 'Generate Bills'}
          </button>
        </form>
      </div>
    </div>
  );
};
