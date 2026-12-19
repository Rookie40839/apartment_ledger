import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import api from '../services/api';
import { apiMessage } from '../services/errors';
import { webRouteFor } from '../services/notificationLinks';

interface NotificationItem {
  id: string;
  title: string;
  body: string;
  link?: string;
  isRead: boolean;
  createdAt: string;
}

// The bell icon in both AdminLayout and ResidentLayout previously had no onClick
// handler at all — it just sat there. This wires it up to the existing
// GET /api/operations/notifications/unread + POST /{id}/read endpoints, which had
// no frontend consumer anywhere in the app before this.
export const NotificationBell: React.FC = () => {
  const [open, setOpen] = useState(false);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [readError, setReadError] = useState('');
  const containerRef = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();
  const { role, userType } = useAuth();
  const resident = userType === 'RESIDENT' || role === 'RESIDENT';

  const fetchUnread = async () => {
    setLoading(true);
    setError('');
    try {
      const res = await api.get('/operations/notifications/unread');
      setNotifications(res.data);
    } catch (err) {
      setError(apiMessage(err, 'Failed to load notifications'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchUnread();
    const interval = setInterval(fetchUnread, 60000); // light polling for unread count
    return () => clearInterval(interval);
  }, []);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const handleSelect = async (n: NotificationItem) => {
    setReadError('');
    try {
      await api.post(`/operations/notifications/${n.id}/read`);
      setNotifications(prev => prev.filter(item => item.id !== n.id));
      setOpen(false);
    } catch (err) {
      // Still opens the page; the list stays open to say why the notification is still there.
      setReadError(`Could not mark it as read. ${apiMessage(err)}`);
    }
    navigate(webRouteFor(n.link, resident));
  };

  return (
    <div className="relative" ref={containerRef}>
      <button
        onClick={() => { setReadError(''); setOpen(prev => !prev); }}
        className="relative w-10 h-10 grid place-items-center rounded-full bg-[var(--color-surface)] border border-[var(--color-border)] text-[var(--color-text)] hover:bg-[var(--color-page)] transition-colors"
        aria-label="Notifications"
      >
        <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8} d="M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9" />
        </svg>
        {notifications.length > 0 && (
          <span className="absolute -top-1 -right-1 bg-[var(--color-danger)] text-white text-[10px] font-bold leading-none rounded-full h-[18px] min-w-[18px] px-1 flex items-center justify-center ring-2 ring-[var(--color-surface)]">
            {notifications.length > 9 ? '9+' : notifications.length}
          </span>
        )}
      </button>

      {open && (
        <div className="card al-enter absolute right-0 mt-2 w-80 z-50 max-h-96 overflow-y-auto">
          <div className="px-4 py-3 border-b border-[var(--color-neutral-200)] flex justify-between items-center">
            <span className="font-semibold text-sm text-[var(--color-neutral-900)]">Notifications</span>
            <button
              className="text-xs font-semibold text-[var(--color-action)] hover:underline"
              onClick={() => { setOpen(false); navigate(resident ? '/resident/notifications' : '/admin/notifications'); }}
            >
              See all
            </button>
          </div>
          {readError && <div className="px-4 py-2 text-xs text-[var(--color-danger)]" role="alert">{readError}</div>}
          {loading ? (
            <div className="p-4 text-sm text-[var(--color-neutral-500)] text-center">Loading...</div>
          ) : error ? (
            <div className="p-4 text-sm text-[var(--color-danger)] text-center">{error}</div>
          ) : notifications.length === 0 ? (
            <div className="p-4 text-sm text-[var(--color-neutral-500)] text-center">You're all caught up.</div>
          ) : (
            notifications.map(n => (
              <button
                key={n.id}
                onClick={() => handleSelect(n)}
                className="w-full text-left px-4 py-3 border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-page)]/60 last:border-b-0"
              >
                <p className="text-sm font-medium text-[var(--color-neutral-900)]">{n.title}</p>
                <p className="text-xs text-[var(--color-neutral-500)] mt-0.5">{n.body}</p>
              </button>
            ))
          )}
        </div>
      )}
    </div>
  );
};
