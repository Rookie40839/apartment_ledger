import React, { useState, useEffect } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { PaymentDetailsSettings } from '../../components/PaymentDetailsSettings';
import { useAuth } from '../../contexts/AuthContext';
import { Alert } from '../../components/ui/Kit';
import { Button } from '../../components/ui/Button';
import { inputCls } from '../../components/ui/styles';
import api from '../../services/api';
import {
  checkBillingForm, toBillingForm, withLateFeeType, type BillingConfig, type BillingForm, type BillingFormErrors,
} from '../../services/billingSettings';
import { apiMessage } from '../../services/errors';
import { canWriteAccounts } from '../../services/permissions';

export const AdminSettings: React.FC = () => {
  const { token, role } = useAuth();
  const write = canWriteAccounts(role);
  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState('');
  const [error, setError] = useState('');
  const [loadError, setLoadError] = useState('');
  const [form, setForm] = useState<BillingForm>(() => toBillingForm({}));
  const [errors, setErrors] = useState<BillingFormErrors>({});

  useEffect(() => {
    const fetchConfig = async () => {
      setLoadError('');
      try {
        const { data } = await api.get<BillingConfig>('/admin/settings/billing');
        setForm(toBillingForm(data));
      } catch (e) {
        setLoadError(apiMessage(e, 'Could not load the billing settings.'));
      }
    };
    fetchConfig();
  }, [token]);

  const handleSave = async () => {
    const checked = checkBillingForm(form);
    setErrors(checked.errors);
    setSuccess('');
    setError('');
    if (!checked.request) return;
    setLoading(true);
    try {
      const { data } = await api.post<BillingConfig>('/admin/settings/billing', checked.request);
      setForm(toBillingForm(data));
      setSuccess(['Settings saved.', data.message].filter(Boolean).join(' '));
    } catch (e) {
      setError(apiMessage(e, 'Could not save the billing settings.'));
    } finally {
      setLoading(false);
    }
  };

  const percentage = form.lateFeeType === 'PERCENTAGE';
  const field = (key: keyof BillingForm, label: string, hint: string, props: React.InputHTMLAttributes<HTMLInputElement> = {}) => (
    <div className="flex-1">
      <label htmlFor={`billing-${key}`} className="block text-[12.5px] font-medium text-[var(--color-neutral-600)] mb-1.5">{label}</label>
      <input
        id={`billing-${key}`}
        className={inputCls}
        value={form[key]}
        onChange={(e) => setForm({ ...form, [key]: e.target.value })}
        {...props}
      />
      {errors[key] && <p className="text-xs text-[var(--color-danger)] mt-1" role="alert">{errors[key]}</p>}
      {hint && <p className="text-xs text-[var(--color-neutral-500)] mt-1">{hint}</p>}
    </div>
  );

  return (
    <div className="space-y-5">
    <PageHeader eyebrow="Settings · Admin" title="Society settings" subtitle="Billing, late fees, payment details and integrations." />
    <div className="card al-enter overflow-hidden">
      <div className="px-5 pt-5 pb-1">
        <h2 className="text-[16px] font-bold text-[var(--color-text)]">Billing and late fees</h2>
      </div>

      <div className="px-5 pb-5 pt-3 max-w-2xl">
        {success && <div className="mb-4"><Alert kind="success">{success}</Alert></div>}

        {!write && <p className="mb-4 text-sm text-[var(--color-neutral-600)]">Read only: your role can see these settings but not change them.</p>}
        {loadError && <div className="mb-4"><Alert>{loadError} Reload the page before changing these settings.</Alert></div>}
        {/* Without the saved values the form shows defaults, and saving would overwrite the real ones. */}
        <fieldset disabled={!write || !!loadError} className="space-y-4">
          {field('maintenance', 'Default maintenance fee (₹)', 'This will be used for auto-generating bills.', { inputMode: 'decimal' })}
          {field('dueDay', 'Due date (day of month)', 'From 1 to 28.', { inputMode: 'numeric' })}

          <div className="flex gap-4">
            <div className="flex-1">
              <label htmlFor="billing-lateFeeType" className="block text-[12.5px] font-medium text-[var(--color-neutral-600)] mb-1.5">Late fee type</label>
              <select
                id="billing-lateFeeType"
                className={inputCls}
                value={form.lateFeeType}
                onChange={(e) => setForm(withLateFeeType(form, e.target.value as BillingForm['lateFeeType']))}
              >
                <option value="FLAT">Flat amount</option>
                <option value="PERCENTAGE">Percentage (%)</option>
              </select>
            </div>
            {field('lateFee', `Late fee value ${percentage ? '(% of the bill)' : '(₹)'}`, 'Leave empty for no late fee.', { inputMode: 'decimal' })}
          </div>
          {field('lateFeeFrom', 'Late fee starts from', 'Bills due before this date get no late fee. If you leave it empty when turning late fees on, they start today.', { type: 'date' })}

          {error && <Alert>{error}</Alert>}
          {write && <div className="pt-2">
            <Button onClick={handleSave} disabled={loading}>
              {loading ? 'Saving...' : 'Save settings'}
            </Button>
          </div>}
        </fieldset>
      </div>
    </div>
    <PaymentDetailsSettings />
    </div>
  );
};
