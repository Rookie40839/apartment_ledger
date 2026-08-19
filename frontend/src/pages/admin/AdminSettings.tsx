import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';

export const AdminSettings: React.FC = () => {
  const { token, user } = useAuth();
  const [societyId, setSocietyId] = useState<string>(''); // In a real app this comes from context or auth

  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState('');
  
  const [config, setConfig] = useState({
    defaultMaintenancePaise: 0,
    dueDayOfMonth: 10,
    lateFeeType: 'FLAT',
    lateFeeValuePaise: 0,
  });

  useEffect(() => {
    // Dummy society ID for now, just fetch first or hardcode
    // To make it dynamic we'd extract societyId from user token
    const fetchConfig = async () => {
      // Just hardcoding the same dummy UUID used across controllers for now
      const id = '00000000-0000-0000-0000-000000000001'; 
      setSocietyId(id);
      
      try {
        const res = await fetch(`/api/admin/settings/billing/${id}`, {
          headers: { 'Authorization': `Bearer ${token}` }
        });
        if (res.ok) {
          const data = await res.json();
          setConfig({
            defaultMaintenancePaise: data.defaultMaintenancePaise || 0,
            dueDayOfMonth: data.dueDayOfMonth || 10,
            lateFeeType: data.lateFeeType || 'FLAT',
            lateFeeValuePaise: data.lateFeeValuePaise || 0,
          });
        }
      } catch (e) {
        console.error(e);
      }
    };
    fetchConfig();
  }, [token]);

  const handleSave = async () => {
    setLoading(true);
    setSuccess('');
    try {
      const res = await fetch('/api/admin/settings/billing', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${token}`
        },
        body: JSON.stringify({
          societyId,
          ...config
        })
      });
      if (res.ok) {
        setSuccess('Settings saved successfully!');
      }
    } catch (e) {
      console.error(e);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] bg-[var(--color-neutral-50)]">
        <h2 className="text-xl font-semibold text-[var(--color-neutral-900)]">Society Settings</h2>
      </div>

      <div className="p-6 max-w-2xl">
        {success && <div className="mb-4 p-3 bg-green-50 text-green-700 rounded border border-green-200">{success}</div>}

        <h3 className="text-lg font-medium text-gray-800 mb-4 border-b pb-2">Billing Configuration</h3>

        <div className="space-y-4">
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Default Maintenance Fee (₹)</label>
            <input 
              type="number"
              className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
              value={config.defaultMaintenancePaise / 100}
              onChange={(e) => setConfig({...config, defaultMaintenancePaise: Math.round(parseFloat(e.target.value) * 100)})}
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
              onChange={(e) => setConfig({...config, dueDayOfMonth: parseInt(e.target.value)})}
            />
          </div>

          <div className="flex gap-4">
            <div className="flex-1">
              <label className="block text-sm font-medium text-gray-700 mb-1">Late Fee Type</label>
              <select 
                className="w-full p-2 border rounded focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none"
                value={config.lateFeeType}
                onChange={(e) => setConfig({...config, lateFeeType: e.target.value})}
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
                  setConfig({...config, lateFeeValuePaise: config.lateFeeType === 'FLAT' ? Math.round(val * 100) : val})
                }}
              />
            </div>
          </div>

          <div className="pt-4 border-t mt-6">
            <button 
              onClick={handleSave}
              disabled={loading}
              className="bg-blue-600 text-white px-6 py-2 rounded shadow hover:bg-blue-700 disabled:opacity-50"
            >
              {loading ? 'Saving...' : 'Save Settings'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
