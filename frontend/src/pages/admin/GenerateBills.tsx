import React, { useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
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
    <div className="space-y-5">
      <PageHeader eyebrow="Billing · Admin" title="Generate bills" subtitle="Bulk maintenance bills for every flat, addressed by apartment code. Amounts and late fees come from your settings." />
    <div className="card al-enter overflow-hidden">
      <div className="p-5 sm:p-6">
        <p className="eyebrow mb-4">Select month</p>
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
          <div className="mb-6 p-3 text-sm bg-[var(--color-action-soft)] text-[var(--color-forest)] border border-[#B3D4C2] rounded-[var(--radius-input)]">
            {message}
          </div>
        )}
        {error && (
          <div className="mb-6 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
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
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">
              Billing month
            </label>
            <input
              type="month"
              required
              min={min}
              max={max}
              value={billingMonth}
              onChange={(e) => { setBillingMonth(e.target.value); setPastDue(''); }}
              className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
            />
          </div>
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">
              Description
            </label>
            <input
              type="text"
              required
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
            />
          </div>
          
          <button
            type="submit"
            disabled={loading || blocked}
            className="w-full h-12 bg-[var(--color-forest)] hover:bg-[var(--color-ink)] text-white font-semibold px-4 rounded-[var(--radius-button)] shadow-[0_4px_12px_rgb(20_56_44/0.22)] transition-colors disabled:opacity-50"
          >
            {loading ? 'Generating...' : 'Generate bills'}
          </button>
        </form>
      </div>
    </div>
    </div>
  );
};
