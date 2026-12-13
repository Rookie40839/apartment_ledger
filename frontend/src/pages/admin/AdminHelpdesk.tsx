import { useState, useEffect } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import api from '../../services/api';

interface Complaint {
  id: string;
  ticketId: string;
  residentId: string;
  aptCode: string;
  categoryId: string;
  title: string;
  description: string;
  status: string;
  assignedTo: string | null;
  createdAt: string;
}

export const AdminHelpdesk = () => {
  const [complaints, setComplaints] = useState<Complaint[]>([]);
  const [loading, setLoading] = useState(true);
  // Notifications link to /admin/helpdesk/:complaintId. Show that complaint, or the list if it is gone.
  const { complaintId } = useParams<{ complaintId?: string }>();
  const navigate = useNavigate();

  const fetchComplaints = async () => {
    try {
      const response = await api.get('/admin/helpdesk/complaints');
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

  useEffect(() => {
    if (loading || !complaintId) return;
    if (complaints.some((c) => c.id === complaintId)) {
      document.getElementById(`complaint-${complaintId}`)?.scrollIntoView({ block: 'center' });
    } else {
      navigate('/admin/helpdesk', { replace: true });
    }
  }, [loading, complaintId, complaints, navigate]);

  // Server rules (ComplaintService.ALLOWED_TRANSITIONS): OPEN -> IN_PROGRESS -> RESOLVED -> CLOSED,
  // and OPEN -> CLOSED only with a reason. A closed complaint is reopened by its resident only.
  const updateStatus = async (id: string, status: string, from: string) => {
    let note = `Status updated to ${status}`;
    if (from === 'OPEN' && status === 'CLOSED') {
      const reason = window.prompt('Why are you closing a complaint nobody worked on?')?.trim();
      if (!reason) return;
      note = reason;
    }
    try {
      await api.post(`/admin/helpdesk/complaints/${id}/status`, {
        status,
        note
      });
      fetchComplaints();
    } catch (error) {
      console.error('Failed to update status', error);
    }
  };

  if (loading) return <div>Loading...</div>;

  return (
    <div className="space-y-6 max-w-6xl mx-auto p-4 sm:p-6 lg:p-8">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-3xl font-extrabold text-[var(--color-neutral-900)] tracking-tight">Helpdesk</h1>
          <p className="mt-2 text-sm text-[var(--color-neutral-600)]">Manage resident complaints</p>
        </div>
      </div>

      <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-[var(--color-neutral-200)]">
            <thead className="bg-[var(--color-neutral-50)]">
              <tr>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Ticket</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Apt</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Title</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Status</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Date</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Action</th>
              </tr>
            </thead>
            <tbody className="bg-white divide-y divide-[var(--color-neutral-200)]">
              {complaints.map((c) => (
                <tr key={c.id} id={`complaint-${c.id}`} className={c.id === complaintId ? 'bg-yellow-50' : undefined}>
                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium text-[var(--color-neutral-900)]">{c.ticketId}</td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-500)]">{c.aptCode}</td>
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
                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium">
                    {c.status !== 'CLOSED' && (
                      <div className="flex gap-2">
                        {c.status === 'OPEN' && (
                          <button onClick={() => updateStatus(c.id, 'IN_PROGRESS', c.status)} className="text-blue-600 hover:text-blue-900">
                            Start
                          </button>
                        )}
                        {c.status === 'IN_PROGRESS' && (
                          <button onClick={() => updateStatus(c.id, 'RESOLVED', c.status)} className="text-green-600 hover:text-green-900">
                            Resolve
                          </button>
                        )}
                        {(c.status === 'OPEN' || c.status === 'RESOLVED') && (
                          <button onClick={() => updateStatus(c.id, 'CLOSED', c.status)} className="text-gray-600 hover:text-gray-900">
                            Close
                          </button>
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              ))}
              {complaints.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-6 py-4 text-center text-sm text-gray-500">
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
