import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';
import { Search, Filter, ShieldAlert } from 'lucide-react';

export const AdminAuditLog: React.FC = () => {
  const { token } = useAuth();
  const [logs, setLogs] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');

  useEffect(() => {
    const fetchLogs = async () => {
      setLoading(true);
      // Hardcoded society UUID for demo purposes
      const societyId = '00000000-0000-0000-0000-000000000001';
      try {
        const res = await fetch(`/api/admin/audit/${societyId}`, {
          headers: { 'Authorization': `Bearer ${token}` }
        });
        if (res.ok) {
          setLogs(await res.json());
        }
      } catch (e) {
        console.error(e);
      } finally {
        setLoading(false);
      }
    };
    fetchLogs();
  }, [token]);

  const filteredLogs = logs.filter(log => 
    log.module?.toLowerCase().includes(searchTerm.toLowerCase()) || 
    log.action?.toLowerCase().includes(searchTerm.toLowerCase()) ||
    log.actorType?.toLowerCase().includes(searchTerm.toLowerCase())
  );

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] bg-[var(--color-neutral-50)] flex justify-between items-center">
        <div className="flex items-center gap-2">
            <ShieldAlert className="text-[var(--color-primary-600)]" size={24} />
            <h2 className="text-xl font-semibold text-[var(--color-neutral-900)]">Audit Logs</h2>
        </div>
        <div className="flex gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-400" size={18} />
              <input 
                type="text" 
                placeholder="Search logs..." 
                value={searchTerm}
                onChange={e => setSearchTerm(e.target.value)}
                className="pl-9 pr-4 py-2 border rounded-lg focus:ring focus:ring-blue-200 focus:border-blue-500 outline-none text-sm"
              />
            </div>
            <button className="flex items-center gap-2 px-3 py-2 border rounded-lg hover:bg-gray-50 text-sm">
                <Filter size={16} /> Filter
            </button>
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full">
          <thead className="bg-[var(--color-neutral-50)] text-[var(--color-neutral-500)] text-xs uppercase tracking-wider">
            <tr>
              <th className="px-6 py-3 text-left font-medium">Timestamp</th>
              <th className="px-6 py-3 text-left font-medium">Actor</th>
              <th className="px-6 py-3 text-left font-medium">Module</th>
              <th className="px-6 py-3 text-left font-medium">Action</th>
              <th className="px-6 py-3 text-left font-medium">Details</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[var(--color-neutral-200)]">
            {loading ? (
              <tr><td colSpan={5} className="px-6 py-8 text-center text-gray-500">Loading audit logs...</td></tr>
            ) : filteredLogs.length === 0 ? (
              <tr><td colSpan={5} className="px-6 py-8 text-center text-gray-500">No logs found.</td></tr>
            ) : (
              filteredLogs.map((log) => (
                <tr key={log.id} className="hover:bg-gray-50">
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-600">
                    {new Date(log.createdAt).toLocaleString()}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap">
                    <span className="text-sm font-medium">{log.actorRole || log.actorType}</span>
                    <p className="text-xs text-gray-500">{log.actorId}</p>
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm">
                    <span className="px-2 py-1 bg-blue-100 text-blue-800 rounded-full text-xs font-medium">
                        {log.module}
                    </span>
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium text-gray-800">
                    {log.action}
                  </td>
                  <td className="px-6 py-4 text-sm text-gray-600 max-w-xs truncate">
                    {log.isEnhanced ? (
                        <div className="text-xs">
                            <span className="text-green-600 block truncate">New: {log.newValue}</span>
                            <span className="text-red-500 block truncate">Old: {log.oldValue}</span>
                        </div>
                    ) : (
                        <span>Target: {log.recordType} ({log.recordId})</span>
                    )}
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
};
