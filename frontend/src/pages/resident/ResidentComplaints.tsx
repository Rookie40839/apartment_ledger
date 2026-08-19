import React, { useState, useEffect } from 'react';
import api from '../../services/api';

interface Complaint {
  id: string;
  ticketId: string;
  title: string;
  description: string;
  status: string;
  createdAt: string;
}

export const ResidentComplaints = () => {
  const [complaints, setComplaints] = useState<Complaint[]>([]);
  const [loading, setLoading] = useState(true);
  
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [categoryId] = useState('11111111-1111-1111-1111-111111111111'); // Dummy UUID for MVP

  const fetchComplaints = async () => {
    try {
      const response = await api.get('/resident/helpdesk/complaints');
      setComplaints(response.data);
    } catch (error) {
      console.error('Failed to fetch complaints', error);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchComplaints();
  }, []);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/resident/helpdesk/complaints', {
        title,
        description,
        categoryId
      });
      setTitle('');
      setDescription('');
      fetchComplaints();
    } catch (error) {
      console.error('Failed to create complaint', error);
    }
  };

  if (loading) return <div>Loading...</div>;

  return (
    <div className="space-y-6 max-w-6xl mx-auto p-4 sm:p-6 lg:p-8">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-3xl font-extrabold text-[var(--color-neutral-900)] tracking-tight">My Complaints</h1>
          <p className="mt-2 text-sm text-[var(--color-neutral-600)]">Log and track your complaints</p>
        </div>
      </div>

      <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6 mb-8">
        <h2 className="text-lg font-medium text-[var(--color-neutral-900)] mb-4">Log New Complaint</h2>
        <form onSubmit={handleSubmit} className="space-y-4 max-w-lg">
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Title</label>
            <input 
              type="text" 
              required
              value={title}
              onChange={e => setTitle(e.target.value)}
              className="w-full rounded-md border border-[var(--color-neutral-300)] px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)]"
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Description</label>
            <textarea 
              required
              value={description}
              onChange={e => setDescription(e.target.value)}
              rows={4}
              className="w-full rounded-md border border-[var(--color-neutral-300)] px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)]"
            />
          </div>
          <button 
            type="submit" 
            className="bg-[var(--color-primary-600)] text-white px-4 py-2 rounded-md font-medium text-sm hover:bg-[var(--color-primary-700)]"
          >
            Submit Complaint
          </button>
        </form>
      </div>

      <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-[var(--color-neutral-200)]">
            <thead className="bg-[var(--color-neutral-50)]">
              <tr>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Ticket</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Title</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Status</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Date</th>
              </tr>
            </thead>
            <tbody className="bg-white divide-y divide-[var(--color-neutral-200)]">
              {complaints.map((c) => (
                <tr key={c.id}>
                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium text-[var(--color-neutral-900)]">{c.ticketId}</td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-900)]">{c.title}</td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-500)]">
                    <span className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full ${
                      c.status === 'OPEN' ? 'bg-red-100 text-red-800' :
                      c.status === 'RESOLVED' ? 'bg-green-100 text-green-800' :
                      'bg-gray-100 text-gray-800'
                    }`}>
                      {c.status}
                    </span>
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-500)]">
                    {new Date(c.createdAt).toLocaleDateString()}
                  </td>
                </tr>
              ))}
              {complaints.length === 0 && (
                <tr>
                  <td colSpan={4} className="px-6 py-4 text-center text-sm text-gray-500">
                    No complaints found.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
