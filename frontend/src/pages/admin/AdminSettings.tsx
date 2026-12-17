import React, { useState, useEffect } from 'react';
import { PaymentDetailsSettings } from '../../components/PaymentDetailsSettings';
import { useAuth } from '../../contexts/AuthContext';
import { Alert } from '../../components/ui/Kit';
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
      <label htmlFor={`billing-${key}`} className="block text-sm font-medium text-gray-700 mb-1">{label}</label>
      <input
        id={`billing-${key}`}
        className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
        value={form[key]}
        onChange={(e) => setForm({ ...form, [key]: e.target.value })}
        {...props}
      />
      {errors[key] && <p className="text-xs text-[var(--color-danger)] mt-1" role="alert">{errors[key]}</p>}
      {hint && <p className="text-xs text-gray-500 mt-1">{hint}</p>}
    </div>
  );

  return (
    <div className="space-y-6">
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] bg-[var(--color-neutral-50)]">
        <h2 className="text-xl font-semibold text-[var(--color-neutral-900)]">Society Settings</h2>
      </div>

      <div className="p-6 max-w-2xl">
        {success && <div className="mb-4 p-3 bg-green-50 text-green-700 rounded border border-green-200">{success}</div>}

        <h3 className="text-lg font-medium text-gray-800 mb-4 border-b pb-2">Billing Configuration</h3>

        {!write && <p className="mb-4 text-sm text-[var(--color-neutral-600)]">Read only: your role can see these settings but not change them.</p>}
        {loadError && <div className="mb-4"><Alert>{loadError} Reload the page before changing these settings.</Alert></div>}
        {/* Without the saved values the form shows defaults, and saving would overwrite the real ones. */}
        <fieldset disabled={!write || !!loadError} className="space-y-4">
          {field('maintenance', 'Default Maintenance Fee (₹)', 'This will be used for auto-generating bills.', { inputMode: 'decimal' })}
          {field('dueDay', 'Due Date (Day of Month)', 'From 1 to 28.', { inputMode: 'numeric' })}

          <div className="flex gap-4">
            <div className="flex-1">
              <label htmlFor="billing-lateFeeType" className="block text-sm font-medium text-gray-700 mb-1">Late Fee Type</label>
              <select
                id="billing-lateFeeType"
                className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
                value={form.lateFeeType}
                onChange={(e) => setForm(withLateFeeType(form, e.target.value as BillingForm['lateFeeType']))}
              >
                <option value="FLAT">Flat Amount</option>
                <option value="PERCENTAGE">Percentage (%)</option>
              </select>
            </div>
            {field('lateFee', `Late Fee Value ${percentage ? '(% of the bill)' : '(₹)'}`, 'Leave empty for no late fee.', { inputMode: 'decimal' })}
          </div>
          {field('lateFeeFrom', 'Late fee starts from', 'Bills due before this date get no late fee. If you leave it empty when turning late fees on, they start today.', { type: 'date' })}

          {error && <Alert>{error}</Alert>}
          {write && <div className="pt-4 border-t mt-6">
            <button
              onClick={handleSave}
              disabled={loading}
              className="bg-blue-600 text-white px-6 py-2 rounded shadow hover:bg-blue-700 disabled:opacity-50"
            >
              {loading ? 'Saving...' : 'Save Settings'}
            </button>
          </div>}
        </fieldset>
      </div>
    </div>
    <PaymentDetailsSettings />
    </div>
  );
};
