import React, { useState, useEffect } from 'react';
import { PaymentDetailsSettings } from '../../components/PaymentDetailsSettings';
import { useAuth } from '../../contexts/AuthContext';
import { Alert } from '../../components/ui/Kit';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { canWriteAccounts } from '../../services/permissions';

export const AdminSettings: React.FC = () => {
  const { token, societyId: authSocietyId, role } = useAuth();
  const write = canWriteAccounts(role);
  const [societyId, setSocietyId] = useState<string>('');

  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState('');
  const [error, setError] = useState('');
  const [loadError, setLoadError] = useState('');

  const [config, setConfig] = useState({
    defaultMaintenancePaise: 0,
    dueDayOfMonth: 10,
    lateFeeType: 'FLAT',
    lateFeeValuePaise: 0,
  });

  useEffect(() => {
    const fetchConfig = async () => {
      setSocietyId(authSocietyId || '');
      setLoadError('');

      try {
        const url = authSocietyId ? `/admin/settings/billing/${authSocietyId}` : '/admin/settings/billing';
        const res = await api.get(url);
        {
          const data = res.data;
          setConfig({
            defaultMaintenancePaise: data.defaultMaintenancePaise || 0,
            dueDayOfMonth: data.dueDayOfMonth || 10,
            lateFeeType: data.lateFeeType || 'FLAT',
            lateFeeValuePaise: data.lateFeeValuePaise || 0,
          });
        }
      } catch (e) {
        setLoadError(apiMessage(e, 'Could not load the billing settings.'));
      }
    };
    fetchConfig();
  }, [token, authSocietyId]);

  const handleSave = async () => {
    setLoading(true);
    setSuccess('');
    setError('');
    try {
      await api.post('/admin/settings/billing', {
        societyId,
        ...config
      });
      setSuccess('Settings saved successfully!');
    } catch (e) {
      setError(apiMessage(e, 'Could not save the billing settings.'));
    } finally {
      setLoading(false);
    }
  };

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
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Default Maintenance Fee (₹)</label>
            <input
              type="number"
              className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
              value={config.defaultMaintenancePaise / 100}
              onChange={(e) => setConfig({ ...config, defaultMaintenancePaise: Math.round(parseFloat(e.target.value) * 100) })}
            />
            <p className="text-xs text-gray-500 mt-1">This will be used for auto-generating bills.</p>
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Due Date (Day of Month)</label>
            <input
              type="number"
              min="1" max="28"
              className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
              value={config.dueDayOfMonth}
              onChange={(e) => setConfig({ ...config, dueDayOfMonth: parseInt(e.target.value) })}
            />
          </div>

          <div className="flex gap-4">
            <div className="flex-1">
              <label className="block text-sm font-medium text-gray-700 mb-1">Late Fee Type</label>
              <select
                className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
                value={config.lateFeeType}
                onChange={(e) => setConfig({ ...config, lateFeeType: e.target.value })}
              >
                <option value="FLAT">Flat Amount</option>
                <option value="PERCENTAGE">Percentage (%)</option>
              </select>
            </div>
            <div className="flex-1">
              <label className="block text-sm font-medium text-gray-700 mb-1">Late Fee Value {config.lateFeeType === 'FLAT' ? '(₹)' : '(%)'}</label>
              <input
                type="number"
                className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
                value={config.lateFeeType === 'FLAT' ? (config.lateFeeValuePaise / 100) : config.lateFeeValuePaise}
                onChange={(e) => {
                  const val = parseFloat(e.target.value) || 0;
                  setConfig({ ...config, lateFeeValuePaise: config.lateFeeType === 'FLAT' ? Math.round(val * 100) : val })
                }}
              />
            </div>
          </div>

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
