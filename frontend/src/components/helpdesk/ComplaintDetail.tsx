import React, { useState } from 'react';
import { Button } from '../ui/Button';
import { Alert, Empty, Field, Loading, Pill } from '../ui/Kit';
import { inputCls, statusTone } from '../ui/styles';
import { useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';

/** WB3 helpdesk detail shared by residents and staff: timeline, photos and comments. */

export interface Complaint {
  id: string;
  ticketId?: string | null;
  title: string;
  description?: string | null;
  status: string;
  createdAt: string;
  resolvedAt?: string | null;
  resolutionNotes?: string | null;
  aptCode?: string | null;
  assignedTo?: string | null;
  categoryId?: string | null;
}

interface TimelineEntry {
  action: string;
  actorType?: string | null;
  createdAt?: string | null;
  oldStatus?: string | null;
  newStatus?: string | null;
  note?: string | null;
}

const complaintTone = (s: string) => (s === 'OPEN' ? 'yellow' : s === 'IN_PROGRESS' ? 'blue' : s === 'RESOLVED' ? 'green' : statusTone(s));

export const StatusPill: React.FC<{ status: string }> = ({ status }) => (
  <Pill tone={complaintTone(status)}>{(status.charAt(0) + status.slice(1).toLowerCase()).replace(/_/g, ' ')}</Pill>
);

const describe = (t: TimelineEntry) => {
  const who = t.actorType === 'RESIDENT' ? 'Resident' : t.actorType ? 'Committee' : 'System';
  switch (t.action) {
    case 'STATUS_CHANGE':
      return `${who} moved it ${t.oldStatus ? `from ${t.oldStatus.replace('_', ' ')} ` : ''}to ${t.newStatus?.replace('_', ' ')}`;
    case 'COMMENT':
      return `${who} commented`;
    case 'ASSIGNMENT':
      return `${who} changed who is working on it`;
    case 'CREATED':
      return `${who} raised the complaint`;
    case 'REOPENED':
      return `${who} reopened it`;
    default:
      return `${who}: ${t.action.replace(/_/g, ' ').toLowerCase()}`;
  }
};

export const ComplaintDetail: React.FC<{
  base: '/admin/helpdesk' | '/resident/helpdesk';
  complaint: Complaint;
  /** Staff and residents may comment; auditors and accountants only read. */
  canComment: boolean;
  actions?: React.ReactNode;
  reloadKey?: number;
}> = ({ base, complaint, canComment, actions, reloadKey = 0 }) => {
  const timeline = useLoad(async () => (await api.get<TimelineEntry[]>(`${base}/complaints/${complaint.id}/timeline`)).data, [complaint.id, reloadKey]);
  const files = useLoad(async () => (await api.get<{ fileName: string; url: string }[]>(`${base}/complaints/${complaint.id}/attachments`)).data, [complaint.id]);
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const send = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!comment.trim()) return;
    setBusy(true);
    setError('');
    try {
      await api.post(`${base}/complaints/${complaint.id}/comment`, { comment: comment.trim() });
      setComment('');
      await timeline.reload();
    } catch (err) {
      setError(apiMessage(err, 'Could not add the comment.'));
    } finally {
      setBusy(false);
    }
  };

  const images = (files.data ?? []).filter((f) => /\.(png|jpe?g|webp)$/i.test(f.fileName));
  const others = (files.data ?? []).filter((f) => !images.includes(f));

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-xs text-[var(--color-neutral-500)]">
            {complaint.ticketId ?? complaint.id.slice(0, 8)}
            {complaint.aptCode ? ` · Flat ${complaint.aptCode}` : ''} · {new Date(complaint.createdAt).toLocaleString('en-IN')}
          </p>
          <h3 className="text-[16px] font-bold text-[var(--color-text)]">{complaint.title}</h3>
        </div>
        <StatusPill status={complaint.status} />
      </div>
      {complaint.description && <p className="whitespace-pre-wrap text-[var(--color-neutral-700)]">{complaint.description}</p>}
      {complaint.resolutionNotes && <Alert kind="success">Resolution: {complaint.resolutionNotes}</Alert>}
      {actions}

      <div>
        <h4 className="font-semibold mb-2">Photos and files</h4>
        {files.loading ? <Loading /> : files.error ? <Alert>{files.error}</Alert> : !files.data?.length ? (
          <p className="text-sm text-[var(--color-neutral-500)]">None attached.</p>
        ) : (
          <div className="flex flex-wrap gap-3">
            {images.map((f) => (
              <a key={f.url} href={f.url} target="_blank" rel="noopener noreferrer" className="block">
                <img src={f.url} alt={f.fileName} className="h-28 w-28 object-cover rounded-lg border border-[var(--color-neutral-200)]" />
              </a>
            ))}
            {others.map((f) => (
              <a key={f.url} href={f.url} target="_blank" rel="noopener noreferrer" className="text-sm text-[var(--color-primary-600)] underline">
                {f.fileName}
              </a>
            ))}
          </div>
        )}
      </div>

      <div>
        <h4 className="font-semibold mb-2">Timeline</h4>
        {timeline.loading ? <Loading /> : timeline.error ? <Alert>{timeline.error}</Alert> : !timeline.data?.length ? <Empty>No activity yet.</Empty> : (
          <ol className="relative border-l border-[var(--color-neutral-200)] ml-2 space-y-4">
            {timeline.data.map((t, i) => (
              <li key={i} className="ml-4">
                <span className="absolute -left-1.5 mt-1.5 h-3 w-3 rounded-full bg-[var(--color-primary-500)]" />
                <p className="text-sm font-medium text-[var(--color-neutral-900)]">{describe(t)}</p>
                {t.note && <p className="text-sm text-[var(--color-neutral-700)] whitespace-pre-wrap">{t.note}</p>}
                {t.createdAt && <p className="text-xs text-[var(--color-neutral-500)]">{new Date(t.createdAt).toLocaleString('en-IN')}</p>}
              </li>
            ))}
          </ol>
        )}
      </div>

      {canComment && complaint.status !== 'CLOSED' && (
        <form onSubmit={send} className="space-y-2">
          {error && <Alert>{error}</Alert>}
          <Field label="Add a comment">
            <textarea className={inputCls} rows={2} value={comment} onChange={(e) => setComment(e.target.value)} />
          </Field>
          <Button type="submit" size="sm" isLoading={busy} disabled={!comment.trim()}>Comment</Button>
        </form>
      )}
    </div>
  );
};
