import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Button } from '../components/ui/Button';
import { Alert, Empty, Loading } from '../components/ui/Kit';
import { Bell, ChevronRight, CreditCard, FileText, MessagesSquare, ReceiptText, Wrench } from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import { Chips, IconTile, PageHeader, type Tone } from '../components/ui/Design';
import { Entrance } from '../components/ui/motion';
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

type Kind = 'ALL' | 'BILLS' | 'PAYMENTS' | 'COMPLAINTS' | 'COMMUNITY';
const kindOf = (type?: string): Exclude<Kind, 'ALL'> | null => {
  const t = (type ?? '').toUpperCase();
  if (t.includes('BILL') || t.includes('LATE_FEE') || t.includes('DUE')) return 'BILLS';
  if (t.includes('PAYMENT') || t.includes('RECEIPT') || t.includes('UTR')) return 'PAYMENTS';
  if (t.includes('COMPLAINT') || t.includes('TICKET') || t.includes('HELPDESK')) return 'COMPLAINTS';
  if (t.includes('NOTICE') || t.includes('MEETING') || t.includes('POLL') || t.includes('DISCUSSION')) return 'COMMUNITY';
  return null;
};
const LOOK: Record<Exclude<Kind, 'ALL'>, { icon: LucideIcon; tone: Tone; label: string }> = {
  BILLS: { icon: FileText, tone: 'amber', label: 'Bills' },
  PAYMENTS: { icon: CreditCard, tone: 'green', label: 'Payments' },
  COMPLAINTS: { icon: Wrench, tone: 'red', label: 'Complaints' },
  COMMUNITY: { icon: MessagesSquare, tone: 'blue', label: 'Community' },
};

export const Notifications: React.FC = () => {
  const { role, userType } = useAuth();
  const resident = userType === 'RESIDENT' || role === 'RESIDENT';
  const navigate = useNavigate();
  const [page, setPage] = useState(0);
  const data = useLoad(async () => (await api.get<Page>('/operations/notifications', { params: { page, size: 20 } })).data, [page]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [kind, setKind] = useState<Kind>('ALL');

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
  const shown = (p?.content ?? []).filter((n) => kind === 'ALL' || kindOf(n.type) === kind);
  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Notifications" title="Notifications" subtitle="Bills, payments, complaints and community. Newest first." />
      <PushOptIn />
      <Chips value={kind} onChange={setKind} options={[['ALL', 'All'], ['BILLS', 'Bills'], ['PAYMENTS', 'Payments'], ['COMPLAINTS', 'Complaints'], ['COMMUNITY', 'Community']]} />
      {error && <Alert>{error}</Alert>}
      {p && (
        <div className="flex items-center justify-between">
          <p className="text-[15px] font-bold">{p.unreadCount} unread</p>
          {p.unreadCount > 0 && (
            <button type="button" disabled={busy} onClick={markAll} className="text-[13px] font-semibold text-[var(--color-action)] hover:underline disabled:opacity-50">
              {busy ? 'Marking...' : 'Mark all read'}
            </button>
          )}
        </div>
      )}
      {data.loading ? <Loading /> : data.error ? <Alert>{data.error}</Alert> : !shown.length ? <div className="card"><Empty>{p?.content.length ? 'Nothing in this group.' : 'No notifications yet.'}</Empty></div> : (
        <>
          <ul className="space-y-3">
            {shown.map((n, i) => {
              const read = n.read ?? n.isRead;
              const k = kindOf(n.type);
              const look = k ? LOOK[k] : { icon: Bell, tone: 'grey' as Tone, label: '' };
              return (
                <Entrance as="li" key={n.id} i={i}>
                  <button onClick={() => open(n)} className="card card-hover w-full text-left p-4 flex gap-3">
                    <IconTile icon={k === 'PAYMENTS' ? ReceiptText : look.icon} tone={look.tone} size={40} />
                    <span className="flex-1 min-w-0">
                      <span className="flex items-center gap-2">
                        <span className={`text-[15px] ${read ? 'font-medium text-[var(--color-text)]' : 'font-semibold text-[var(--color-text)]'}`}>{n.title}</span>
                        {!read && <span className="w-2 h-2 rounded-full bg-[var(--color-danger)] shrink-0" aria-label="Unread" />}
                      </span>
                      <span className="block mt-0.5 text-[13.5px] text-[var(--color-text-muted)]">{n.body}</span>
                      <span className="mt-2 flex items-center gap-2 text-xs text-[var(--color-text-muted)]">
                        {look.label && <span className="h-5 px-2 rounded-md bg-[var(--color-page)] grid place-items-center font-medium">{look.label}</span>}
                        {new Date(n.createdAt).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })}
                        <span className="ml-auto inline-flex items-center font-semibold text-[var(--color-action)]">Open <ChevronRight size={14} /></span>
                      </span>
                    </span>
                  </button>
                </Entrance>
              );
            })}
          </ul>
          {p && p.totalPages > 1 && (
            <div className="flex justify-between items-center">
              <Button size="sm" variant="ghost" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</Button>
              <span className="text-sm text-[var(--color-text-muted)]">Page {page + 1} of {p.totalPages}</span>
              <Button size="sm" variant="ghost" disabled={page + 1 >= p.totalPages} onClick={() => setPage(page + 1)}>Older</Button>
            </div>
          )}
        </>
      )}
    </div>
  );
};
