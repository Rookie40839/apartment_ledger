import { useState, useEffect } from 'react';
import api from '../../services/api';

interface Notice {
  id: string;
  title: string;
  body: string;
  isUrgent: boolean;
  createdAt: string;
}

export const ResidentNoticeBoard = () => {
  const [notices, setNotices] = useState<Notice[]>([]);
  const [loading, setLoading] = useState(true);

  const fetchNotices = async () => {
    try {
      const response = await api.get('/community/notices');
      setNotices(response.data);
    } catch (error) {
      console.error('Failed to fetch notices', error);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchNotices();
  }, []);

  if (loading) return <div>Loading...</div>;

  return (
    <div className="space-y-6 max-w-6xl mx-auto p-4 sm:p-6 lg:p-8">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-3xl font-extrabold text-[var(--color-neutral-900)] tracking-tight">Notice Board</h1>
          <p className="mt-2 text-sm text-[var(--color-neutral-600)]">Stay updated with the latest society announcements</p>
        </div>
      </div>

      <div className="grid gap-6">
        {notices.map((n) => (
          <div key={n.id} className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6">
            <div className="flex justify-between items-start mb-4">
              <h2 className="text-xl font-bold text-[var(--color-neutral-900)] flex items-center gap-2">
                {n.title}
                {n.isUrgent && (
                  <span className="px-2 py-1 text-xs font-semibold bg-red-100 text-red-800 rounded-full">URGENT</span>
                )}
              </h2>
              <span className="text-sm text-[var(--color-neutral-500)]">
                {new Date(n.createdAt).toLocaleDateString()}
              </span>
            </div>
            <p className="text-[var(--color-neutral-700)] whitespace-pre-wrap">{n.body}</p>
          </div>
        ))}
        {notices.length === 0 && (
          <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-8 text-center text-[var(--color-neutral-500)]">
            No active notices.
          </div>
        )}
      </div>
    </div>
  );
};
