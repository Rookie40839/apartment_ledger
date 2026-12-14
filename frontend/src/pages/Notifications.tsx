import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Button } from '../components/ui/Button';
import { Alert, Empty, Loading, Panel, Pill } from '../components/ui/Kit';
import { useAuth } from '../contexts/AuthContext';
import { useLoad } from '../hooks/useLoad';
import api from '../services/api';
import { apiMessage } from '../services/errors';
import { webRouteFor } from '../services/notificationLinks';
import { PushOptIn } from '../components/PushOptIn';

/** WB3: every notification, a page at a time, with mark-read and mark-all-read. */

interface Item {
  id: string;
  type?: string;
  title: string;
  body: string;
  link?: string | null;
  read?: boolean;
  isRead?: boolean;
  createdAt: string;
}
interface Page {
  content: Item[];
  page: number;
  totalPages: number;
  unreadCount: number;
}

export const Notifications: React.FC = () => {
  const { role, userType } = useAuth();
  const resident = userType === 'RESIDENT' || role === 'RESIDENT';
  const navigate = useNavigate();
  const [page, setPage] = useState(0);
  const data = useLoad(async () => (await api.get<Page>('/operations/notifications', { params: { page, size: 20 } })).data, [page]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const open = async (n: Item) => {
    if (!(n.read ?? n.isRead)) {
      try {
        await api.post(`/operations/notifications/${n.id}/read`);
      } catch {
        // Still open the page; it stays unread.
      }
    }
    navigate(webRouteFor(n.link, resident));
  };

  const markAll = async () => {
    setBusy(true);
    setError('');
    try {
      await api.post('/operations/notifications/mark-all-read');
      await data.reload();
    } catch (e) {
      setError(apiMessage(e, 'Could not mark them as read.'));
    } finally {
      setBusy(false);
    }
  };

  const p = data.data;
  return (
    <div className="space-y-4">
    <PushOptIn />
    <Panel
      title="Notifications"
      actions={p && p.unreadCount > 0 ? <Button size="sm" variant="secondary" isLoading={busy} onClick={markAll}>Mark all as read ({p.unreadCount})</Button> : undefined}
    >
      {error && <Alert>{error}</Alert>}
      {data.loading ? <Loading /> : data.error ? <Alert>{data.error}</Alert> : !p?.content.length ? <Empty>No notifications yet.</Empty> : (
        <>
          <ul className="divide-y divide-[var(--color-neutral-100)]">
            {p.content.map((n) => {
              const read = n.read ?? n.isRead;
              return (
                <li key={n.id}>
                  <button onClick={() => open(n)} className={`w-full text-left py-3 px-2 rounded hover:bg-[var(--color-neutral-50)] ${read ? '' : 'bg-[var(--color-action-soft)]/60'}`}>
                    <div className="flex justify-between gap-3">
                      <p className={`text-sm ${read ? 'text-[var(--color-neutral-700)]' : 'font-semibold text-[var(--color-neutral-900)]'}`}>{n.title}</p>
                      {!read && <Pill tone="blue">New</Pill>}
                    </div>
                    <p className="text-sm text-[var(--color-neutral-600)]">{n.body}</p>
                    <p className="text-xs text-[var(--color-neutral-500)] mt-1">{new Date(n.createdAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })}</p>
                  </button>
                </li>
              );
            })}
          </ul>
          {p.totalPages > 1 && (
            <div className="flex justify-between items-center">
              <Button size="sm" variant="ghost" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</Button>
              <span className="text-sm text-[var(--color-neutral-500)]">Page {page + 1} of {p.totalPages}</span>
              <Button size="sm" variant="ghost" disabled={page + 1 >= p.totalPages} onClick={() => setPage(page + 1)}>Older</Button>
            </div>
          )}
        </>
      )}
    </Panel>
    </div>
  );
};
