import React, { useState } from 'react';
import { Button } from '../components/ui/Button';
import { Alert, Empty, Field, Loading, Pill } from '../components/ui/Kit';
import { Clock, MapPin, MessageSquare, Pin } from 'lucide-react';
import { PageHeader, Segmented, Surface } from '../components/ui/Design';
import { AnimatedBar } from '../components/ui/motion';
import { initialsOf } from '../services/format';
import { inputCls } from '../components/ui/styles';
import { useAuth } from '../contexts/AuthContext';
import { useLoad } from '../hooks/useLoad';
import api from '../services/api';
import { apiMessage } from '../services/errors';
import { openSignedUrl, putPresigned } from '../services/files';
import { canManageCommunity, canWrite } from '../services/permissions';

/**
 * WB3: notices (with expiry), meetings (with minutes), polls (one vote per flat; admins create) and
 * discussions. One page for residents and staff; which buttons show depends on the role (FT3).
 */

const base = '/community';
type Tab = 'notices' | 'meetings' | 'polls' | 'discussions';

interface Notice { id: string; title: string; body: string; urgent?: boolean; isUrgent?: boolean; expiryDate?: string | null; createdAt?: string }
interface Meeting { id: string; title: string; scheduledAt: string; venue?: string | null; agenda?: string | null; hasMinutes?: boolean; myRsvp?: string | null }
interface PollOption { id: string; text: string; votes?: number | null }
interface Poll { id: string; title: string; description?: string | null; open: boolean; hasVoted: boolean; expiresAt?: string | null; totalVotes?: number | null; options: PollOption[] }
interface Discussion { id: string; title: string; body: string; pinned?: boolean; isPinned?: boolean; closed?: boolean; isClosed?: boolean; authorType?: string; authorName?: string | null; replyCount?: number | null; createdAt?: string }
interface Reply { id: string; body: string; authorType?: string; createdAt?: string }

const when = (s?: string | null) => (s ? new Date(s).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '');
const Card: React.FC<{ children: React.ReactNode }> = ({ children }) => <div className="card al-enter p-4 sm:p-5 space-y-2">{children}</div>;
const FormCard: React.FC<{ children: React.ReactNode; onSubmit: (e: React.FormEvent) => void; title: string }> = ({ children, onSubmit, title }) => (
  <Surface>
    <form onSubmit={onSubmit} className="space-y-3">
      <h3 className="text-[16px] font-bold">{title}</h3>
      {children}
    </form>
  </Surface>
);
/** "Fri 18 Dec · 7:00 pm" */
const meetingWhen = (s: string) => {
  const d = new Date(s);
  return `${d.toLocaleDateString('en-IN', { weekday: 'short', day: 'numeric', month: 'short' })} · ${d.toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })}`;
};
const countdown = (s: string, now: number) => {
  const m = Math.floor((new Date(s).getTime() - now) / 60000);
  return m <= 0 ? null : `${Math.floor(m / 1440)}d ${Math.floor((m % 1440) / 60)}h ${m % 60}m`;
};

const Notices: React.FC<{ manage: boolean; resident: boolean }> = ({ manage, resident }) => {
  const list = useLoad(async () => (await api.get<Notice[]>(`${base}/notices`)).data);
  const [form, setForm] = useState({ title: '', body: '', urgent: false, expiryDate: '' });
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [busy, setBusy] = useState('');
  const [acked, setAcked] = useState<Set<string>>(new Set());

  const create = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.title.trim() || !form.body.trim()) return setMsg({ kind: 'error', text: 'A notice needs a title and some text.' });
    setBusy('create');
    try {
      await api.post(`${base}/admin/notices`, { title: form.title.trim(), body: form.body.trim(), urgent: form.urgent, expiryDate: form.expiryDate || null });
      setForm({ title: '', body: '', urgent: false, expiryDate: '' });
      setMsg({ kind: 'success', text: 'Notice posted. Residents have been told.' });
      await list.reload();
    } catch (err) {
      setMsg({ kind: 'error', text: apiMessage(err, 'Could not post the notice.') });
    } finally {
      setBusy('');
    }
  };

  const act = async (id: string, kind: 'archive' | 'ack') => {
    setBusy(id);
    try {
      if (kind === 'archive') {
        await api.delete(`${base}/admin/notices/${id}`);
        await list.reload();
      } else {
        await api.post(`${base}/notices/${id}/acknowledge`);
        setAcked(new Set(acked).add(id));
      }
    } catch (err) {
      setMsg({ kind: 'error', text: apiMessage(err, 'That did not work.') });
    } finally {
      setBusy('');
    }
  };

  return (
    <div className="space-y-4">
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {manage && (
        <FormCard onSubmit={create} title="Post a notice">
          <Field label="Title"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></Field>
          <Field label="Notice"><textarea className={inputCls} rows={3} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} /></Field>
          <div className="flex flex-wrap gap-4 items-end">
            <Field label="Remove after (optional)" hint="Taken down automatically after this date.">
              <input type="date" className={inputCls} value={form.expiryDate} onChange={(e) => setForm({ ...form, expiryDate: e.target.value })} />
            </Field>
            <label className="flex items-center gap-2 text-sm pb-6">
              <input type="checkbox" checked={form.urgent} onChange={(e) => setForm({ ...form, urgent: e.target.checked })} /> Urgent
            </label>
          </div>
          <Button type="submit" isLoading={busy === 'create'}>Post notice</Button>
        </FormCard>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No notices right now.</Empty> : list.data.map((n) => (
        <Card key={n.id}>
          <div className="flex flex-wrap justify-between gap-2">
            <div className="min-w-0">
              <div className="flex items-center gap-2 mb-1.5">
                {(n.urgent ?? n.isUrgent) ? <Pill tone="red">Urgent</Pill> : <Pill tone="grey">Notice</Pill>}
                {n.createdAt && Date.now() - new Date(n.createdAt).getTime() < 3 * 864e5 && (
                  <span className="h-6 px-2 rounded-md bg-[var(--color-ink)] text-white text-[11px] font-semibold grid place-items-center">New</span>
                )}
              </div>
              <h3 className="text-[16px] font-semibold text-[var(--color-text)]">{n.title}</h3>
            </div>
            <div className="flex gap-2">
              {resident && (acked.has(n.id) ? <Pill tone="green">Seen</Pill> : <Button size="sm" variant="secondary" isLoading={busy === n.id} onClick={() => act(n.id, 'ack')}>Mark as seen</Button>)}
              {manage && <Button size="sm" variant="ghost" isLoading={busy === n.id} onClick={() => act(n.id, 'archive')}>Take down</Button>}
            </div>
          </div>
          <p className="whitespace-pre-wrap text-[14px] text-[var(--color-text)]">{n.body}</p>
          <p className="text-xs text-[var(--color-text-muted)]">{when(n.createdAt)}{n.expiryDate ? ` · Expires ${new Date(n.expiryDate).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' })}` : ''}</p>
        </Card>
      ))}
    </div>
  );
};

const NO_MEETING = { title: '', at: '', venue: '', agenda: '' };
/** The value a datetime-local field takes, in this computer's time. */
const localInput = (iso: string) => {
  const d = new Date(iso);
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
};

const Meetings: React.FC<{ manage: boolean; resident: boolean }> = ({ manage, resident }) => {
  const list = useLoad(async () => (await api.get<Meeting[]>(`${base}/meetings`)).data);
  const [form, setForm] = useState(NO_MEETING);
  const [editing, setEditing] = useState<string | null>(null);
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [busy, setBusy] = useState('');
  const [rsvp, setRsvp] = useState<Record<string, string>>({});

  const run = async (key: string, fn: () => Promise<void>, fallback: string) => {
    setBusy(key);
    setMsg(null);
    try {
      await fn();
    } catch (err) {
      setMsg({ kind: 'error', text: apiMessage(err, fallback) });
    } finally {
      setBusy('');
    }
  };

  const schedule = (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.title.trim() || !form.at) return setMsg({ kind: 'error', text: 'A meeting needs a title and a date and time.' });
    if (new Date(form.at).getTime() <= Date.now()) return setMsg({ kind: 'error', text: 'Choose a date and time in the future.' });
    run('create', async () => {
      const meeting = {
        title: form.title.trim(),
        scheduledAt: new Date(form.at).toISOString(),
        venue: form.venue.trim() || null,
        agenda: form.agenda.trim() || null,
      };
      if (editing) await api.put(`${base}/admin/meetings/${editing}`, meeting);
      else await api.post(`${base}/admin/meetings`, meeting);
      setForm(NO_MEETING);
      setEditing(null);
      setMsg({ kind: 'success', text: editing ? 'Meeting changed. Residents have been told.' : 'Meeting scheduled.' });
      await list.reload();
    }, editing ? 'Could not change the meeting.' : 'Could not schedule the meeting.');
  };

  const edit = (m: Meeting) => {
    setMsg(null);
    setEditing(m.id);
    setForm({ title: m.title, at: localInput(m.scheduledAt), venue: m.venue ?? '', agenda: m.agenda ?? '' });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const cancel = (m: Meeting) => {
    if (!window.confirm(`Cancel "${m.title}"? It is removed from the list and residents are told.`)) return;
    run(`c${m.id}`, async () => {
      await api.delete(`${base}/admin/meetings/${m.id}`);
      if (editing === m.id) {
        setEditing(null);
        setForm(NO_MEETING);
      }
      setMsg({ kind: 'success', text: 'Meeting cancelled. Residents have been told.' });
      await list.reload();
    }, 'Could not cancel the meeting.');
  };

  const uploadMinutes = (m: Meeting, file: File | undefined) => {
    if (!file) return;
    if (file.type !== 'application/pdf') return setMsg({ kind: 'error', text: 'Minutes must be a PDF.' });
    if (file.size > 10 * 1024 * 1024) return setMsg({ kind: 'error', text: 'Minutes must be 10 MB or smaller.' });
    run(m.id, async () => {
      const target = (await api.post<{ url: string; s3Key: string }>(`${base}/admin/meetings/${m.id}/minutes-upload-url`, { contentType: 'application/pdf', sizeBytes: file.size })).data;
      await putPresigned(target.url, file, 'application/pdf');
      await api.post(`${base}/admin/meetings/${m.id}/minutes`, { s3Key: target.s3Key });
      setMsg({ kind: 'success', text: `Minutes uploaded for "${m.title}".` });
      await list.reload();
    }, 'Could not upload the minutes.');
  };

  const viewMinutes = (m: Meeting) =>
    run(`v${m.id}`, async () => {
      const res = await api.get<{ url: string }>(`${base}/meetings/${m.id}/minutes-url`);
      openSignedUrl(res.data.url);
    }, 'Could not open the minutes.');

  const now = Date.now();
  return (
    <div className="space-y-4">
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {manage && (
        <FormCard onSubmit={schedule} title={editing ? 'Change the meeting' : 'Schedule a meeting'}>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Title"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></Field>
            <Field label="Date and time"><input type="datetime-local" className={inputCls} value={form.at} onChange={(e) => setForm({ ...form, at: e.target.value })} /></Field>
            <Field label="Venue"><input className={inputCls} value={form.venue} onChange={(e) => setForm({ ...form, venue: e.target.value })} /></Field>
          </div>
          <Field label="Agenda"><textarea className={inputCls} rows={2} value={form.agenda} onChange={(e) => setForm({ ...form, agenda: e.target.value })} /></Field>
          {editing && <p className="text-xs text-[var(--color-text-muted)]">If you change the date or time, residents are asked to reply again.</p>}
          <div className="flex gap-2">
            <Button type="submit" isLoading={busy === 'create'}>{editing ? 'Save changes' : 'Schedule'}</Button>
            {editing && <Button type="button" variant="ghost" onClick={() => { setEditing(null); setForm(NO_MEETING); }}>Keep as it was</Button>}
          </div>
        </FormCard>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No meetings yet.</Empty> : list.data.map((m) => {
        const upcoming = new Date(m.scheduledAt).getTime() > now;
        return (
          <Card key={m.id}>
            <div className="flex flex-wrap justify-between items-center gap-2">
              <p className="eyebrow">{meetingWhen(m.scheduledAt)}</p>
              {upcoming && countdown(m.scheduledAt, now) ? (
                <span className="inline-flex items-center gap-1 h-6 px-2.5 rounded-full bg-[var(--color-ink)] text-[var(--color-warning)] mono text-[11px]">
                  <Clock size={12} aria-hidden="true" /> {countdown(m.scheduledAt, now)}
                </span>
              ) : (
                <Pill tone="grey">Held</Pill>
              )}
            </div>
            <h3 className="text-[17px] font-semibold text-[var(--color-text)]">{m.title}</h3>
            {m.venue && <p className="flex items-center gap-1.5 text-sm text-[var(--color-text-muted)]"><MapPin size={14} aria-hidden="true" />{m.venue}</p>}
            {m.agenda && <p className="whitespace-pre-wrap text-[13.5px] text-[var(--color-text-muted)]">Agenda: {m.agenda}</p>}
            <div className="flex flex-wrap gap-2 items-center pt-2 border-t border-[var(--color-border)]">
              {m.hasMinutes && <Button size="sm" variant="secondary" isLoading={busy === `v${m.id}`} onClick={() => viewMinutes(m)}>View minutes</Button>}
              {manage && !upcoming && (
                <label className="text-sm font-semibold text-[var(--color-action)] cursor-pointer">
                  {busy === m.id ? 'Uploading...' : m.hasMinutes ? 'Replace minutes (PDF)' : 'Upload minutes (PDF)'}
                  <input type="file" accept="application/pdf" className="hidden" disabled={busy === m.id} onChange={(e) => { uploadMinutes(m, e.target.files?.[0]); e.target.value = ''; }} />
                </label>
              )}
              {manage && upcoming && (
                <>
                  <Button size="sm" variant="secondary" onClick={() => edit(m)}>Change</Button>
                  <Button size="sm" variant="ghost" isLoading={busy === `c${m.id}`} onClick={() => cancel(m)}>Cancel meeting</Button>
                </>
              )}
              {resident && upcoming && (['ATTENDING', 'NOT_ATTENDING', 'MAYBE'] as const).map((r) => (
                <Button key={r} size="sm" className="rounded-full" variant={(rsvp[m.id] ?? m.myRsvp) === r ? 'primary' : 'secondary'} isLoading={busy === `r${m.id}${r}`}
                  onClick={() => run(`r${m.id}${r}`, async () => { await api.post(`${base}/resident/meetings/${m.id}/rsvp`, { response: r }); setRsvp({ ...rsvp, [m.id]: r }); }, 'Could not save your reply.')}>
                  {r === 'ATTENDING' ? 'Attending' : r === 'NOT_ATTENDING' ? 'Not going' : 'Maybe'}
                </Button>
              ))}
            </div>
          </Card>
        );
      })}
    </div>
  );
};

const Polls: React.FC<{ manage: boolean; resident: boolean }> = ({ manage, resident }) => {
  const list = useLoad(async () => (await api.get<Poll[]>(`${base}/polls`)).data);
  const [form, setForm] = useState({ title: '', description: '', expiresAt: '', options: ['', ''] });
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [busy, setBusy] = useState('');
  const [choice, setChoice] = useState<Record<string, string>>({});

  const run = async (key: string, fn: () => Promise<void>, fallback: string) => {
    setBusy(key);
    setMsg(null);
    try {
      await fn();
    } catch (err) {
      setMsg({ kind: 'error', text: apiMessage(err, fallback) });
    } finally {
      setBusy('');
    }
  };

  const create = (e: React.FormEvent) => {
    e.preventDefault();
    const options = form.options.map((o) => o.trim()).filter(Boolean);
    if (!form.title.trim()) return setMsg({ kind: 'error', text: 'A poll needs a question.' });
    if (options.length < 2) return setMsg({ kind: 'error', text: 'Give at least two choices.' });
    run('create', async () => {
      await api.post(`${base}/admin/polls`, {
        title: form.title.trim(),
        description: form.description.trim() || null,
        expiresAt: form.expiresAt ? new Date(form.expiresAt).toISOString() : null,
        options,
      });
      setForm({ title: '', description: '', expiresAt: '', options: ['', ''] });
      setMsg({ kind: 'success', text: 'Poll created. Residents have been told.' });
      await list.reload();
    }, 'Could not create the poll.');
  };

  return (
    <div className="space-y-4">
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {manage && (
        <FormCard onSubmit={create} title="Create a poll">
          <Field label="Question"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></Field>
          <Field label="Details (optional)"><textarea className={inputCls} rows={2} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></Field>
          {form.options.map((o, i) => (
            <Field key={i} label={`Choice ${i + 1}`}>
              <input className={inputCls} value={o} onChange={(e) => setForm({ ...form, options: form.options.map((x, j) => (j === i ? e.target.value : x)) })} />
            </Field>
          ))}
          <div className="flex flex-wrap gap-3 items-end">
            {form.options.length < 10 && <Button type="button" size="sm" variant="ghost" onClick={() => setForm({ ...form, options: [...form.options, ''] })}>Add a choice</Button>}
            <Field label="Closes at (optional)"><input type="datetime-local" className={inputCls} value={form.expiresAt} onChange={(e) => setForm({ ...form, expiresAt: e.target.value })} /></Field>
          </div>
          <Button type="submit" isLoading={busy === 'create'}>Create poll</Button>
        </FormCard>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No polls yet.</Empty> : list.data.map((p) => {
        const results = p.totalVotes != null;
        const canVote = resident && p.open && !p.hasVoted;
        return (
          <Card key={p.id}>
            <div className="flex flex-wrap justify-between gap-2">
              <h3 className="text-[17px] font-semibold">{p.title}</h3>
              <div className="flex gap-2 items-center">
                {p.hasVoted && <Pill tone="green">Your flat voted</Pill>}
                <Pill tone={p.open ? 'blue' : 'grey'}>{p.open ? (p.expiresAt ? `Open until ${when(p.expiresAt)}` : 'Open') : 'Closed'}</Pill>
                {manage && p.open && <Button size="sm" variant="ghost" isLoading={busy === `c${p.id}`} onClick={() => run(`c${p.id}`, async () => { await api.post(`${base}/admin/polls/${p.id}/close`); await list.reload(); }, 'Could not close the poll.')}>Close poll</Button>}
                {manage && (
                  <Button size="sm" variant="ghost" isLoading={busy === `d${p.id}`} onClick={() => {
                    if (!window.confirm(`Remove "${p.title}"? Residents will no longer see it or its results.`)) return;
                    run(`d${p.id}`, async () => { await api.delete(`${base}/admin/polls/${p.id}`); await list.reload(); }, 'Could not remove the poll.');
                  }}>Remove</Button>
                )}
              </div>
            </div>
            {p.description && <p className="text-[var(--color-neutral-700)]">{p.description}</p>}
            <div className="space-y-2">
              {p.options.map((o) => {
                const pct = results && p.totalVotes ? Math.round(((o.votes ?? 0) * 100) / p.totalVotes) : 0;
                return canVote ? (
                  <label key={o.id} className={`flex items-center gap-2.5 h-11 px-3.5 rounded-[var(--radius-button)] border text-sm cursor-pointer transition-colors ${choice[p.id] === o.id ? 'border-[var(--color-action)] bg-[var(--color-action-soft)]' : 'border-[var(--color-border)] hover:bg-[var(--color-page)]'}`}>
                    <input type="radio" name={`poll-${p.id}`} checked={choice[p.id] === o.id} onChange={() => setChoice({ ...choice, [p.id]: o.id })} /> {o.text}
                  </label>
                ) : (
                  <div key={o.id} className="text-sm">
                    <div className="flex justify-between mb-1"><span className="font-medium">{o.text}</span>{results && <span className="tnum text-[var(--color-text-muted)]">{o.votes ?? 0} ({pct}%)</span>}</div>
                    {results && <AnimatedBar value={pct / 100} height={7} />}
                  </div>
                );
              })}
            </div>
            {results ? <p className="text-xs text-[var(--color-neutral-500)]">{p.totalVotes} vote{p.totalVotes === 1 ? '' : 's'}</p> : !canVote && <p className="text-xs text-[var(--color-neutral-500)]">Results show after your flat votes or the poll closes.</p>}
            {canVote && (
              <Button size="sm" disabled={!choice[p.id]} isLoading={busy === `v${p.id}`}
                onClick={() => run(`v${p.id}`, async () => { await api.post(`${base}/resident/polls/${p.id}/vote`, { optionId: choice[p.id] }); await list.reload(); }, 'Could not record your vote.')}>
                Vote
              </Button>
            )}
          </Card>
        );
      })}
    </div>
  );
};

const Discussions: React.FC<{ manage: boolean; canPost: boolean }> = ({ manage, canPost }) => {
  const list = useLoad(async () => (await api.get<Discussion[]>(`${base}/discussions`)).data);
  const [open, setOpen] = useState<string | null>(null);
  const replies = useLoad(async () => (open ? (await api.get<Reply[]>(`${base}/discussions/${open}/replies`)).data : []), [open]);
  const [form, setForm] = useState({ title: '', body: '' });
  const [replyText, setReplyText] = useState('');
  const [starting, setStarting] = useState(false);
  const [msg, setMsg] = useState('');
  const [reported, setReported] = useState('');
  const [busy, setBusy] = useState('');

  const run = async (key: string, fn: () => Promise<void>) => {
    setBusy(key);
    setMsg('');
    setReported('');
    try {
      await fn();
    } catch (err) {
      setMsg(apiMessage(err, 'That did not work.'));
    } finally {
      setBusy('');
    }
  };

  /** Tells the society's admins about a discussion, or one reply in it. */
  const report = (discussionId: string, replyId: string | null) => {
    const reason = window.prompt("What is wrong with this post? Your society's admins will see it, who wrote it and your reason.")?.trim();
    if (!reason) return;
    run(`r${replyId ?? discussionId}`, async () => {
      await api.post(`${base}/discussions/${discussionId}/report`, { replyId, reason: reason.slice(0, 500) });
      setReported("Reported. Your society's admins have been told.");
    });
  };

  return (
    <div className="space-y-4">
      {msg && <Alert>{msg}</Alert>}
      {reported && <p role="status" className="text-sm text-[var(--color-text-muted)]">{reported}</p>}
      {canPost && !starting && <Button size="sm" className="rounded-full" onClick={() => setStarting(true)}>+ New thread</Button>}
      {starting && (
        <Surface><form className="space-y-3" onSubmit={(e) => {
          e.preventDefault();
          if (!form.title.trim() || !form.body.trim()) return setMsg('Add a title and some text.');
          run('create', async () => { await api.post(`${base}/discussions`, { title: form.title.trim(), body: form.body.trim() }); setForm({ title: '', body: '' }); setStarting(false); await list.reload(); });
        }}>
          <Field label="Title"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></Field>
          <Field label="What do you want to discuss?"><textarea className={inputCls} rows={3} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} /></Field>
          <div className="flex gap-2"><Button type="submit" isLoading={busy === 'create'}>Post</Button><Button type="button" variant="ghost" onClick={() => setStarting(false)}>Cancel</Button></div>
        </form></Surface>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No discussions yet.</Empty> : list.data.map((d) => {
        const pinned = d.pinned ?? d.isPinned;
        const closed = d.closed ?? d.isClosed;
        return (
          <Card key={d.id}>
            <div className="flex flex-wrap justify-between gap-2">
              <div className="flex items-center gap-3 min-w-0">
                <span className={`w-10 h-10 shrink-0 rounded-full grid place-items-center text-xs font-bold ${d.authorType === 'ADMIN' ? 'bg-[var(--color-ink)] text-white' : 'bg-[var(--color-action-soft)] text-[var(--color-forest)]'}`} aria-hidden="true">
                  {initialsOf(d.authorName ?? (d.authorType === 'ADMIN' ? 'Committee' : 'Resident'))}
                </span>
                <p className="text-xs text-[var(--color-text-muted)] truncate">
                  {[d.authorName, d.authorType === 'ADMIN' ? 'Committee' : 'Resident', when(d.createdAt)].filter(Boolean).join(' · ')}
                </p>
              </div>
              {manage && (
                <div className="flex gap-2">
                  <Button size="sm" variant="ghost" isLoading={busy === `p${d.id}`} onClick={() => run(`p${d.id}`, async () => { await api.post(`${base}/admin/discussions/${d.id}/pin`); await list.reload(); })}>{pinned ? 'Unpin' : 'Pin'}</Button>
                  <Button size="sm" variant="ghost" isLoading={busy === `x${d.id}`} onClick={() => run(`x${d.id}`, async () => { await api.post(`${base}/admin/discussions/${d.id}/close`); await list.reload(); })}>{closed ? 'Reopen' : 'Close'}</Button>
                  <Button size="sm" variant="ghost" isLoading={busy === `d${d.id}`} onClick={() => {
                    if (!window.confirm(`Remove "${d.title}" and its replies? Nobody will see it any more.`)) return;
                    run(`d${d.id}`, async () => { await api.delete(`${base}/admin/discussions/${d.id}`); if (open === d.id) setOpen(null); await list.reload(); });
                  }}>Remove</Button>
                </div>
              )}
            </div>
            <h3 className="text-[16px] font-semibold text-[var(--color-text)]">{d.title}</h3>
            <p className="whitespace-pre-wrap text-[14px] text-[var(--color-text-muted)]">{d.body}</p>
            <div className="flex items-center justify-between gap-3 pt-1">
              <span className="flex items-center gap-2">
                {pinned && <span className="inline-flex items-center gap-1 text-xs font-medium text-[var(--color-text-muted)]"><Pin size={13} aria-hidden="true" /> Pinned</span>}
                {closed && <Pill>Closed</Pill>}
                <button className="text-xs text-[var(--color-text-muted)] hover:underline" onClick={() => report(d.id, null)}>Report</button>
              </span>
              <button className="inline-flex items-center gap-1.5 text-[13px] font-semibold text-[var(--color-action)] hover:underline" onClick={() => { setOpen(open === d.id ? null : d.id); setReplyText(''); }}>
                <MessageSquare size={14} aria-hidden="true" />
                {open === d.id ? 'Hide replies' : d.replyCount != null ? `${d.replyCount} repl${d.replyCount === 1 ? 'y' : 'ies'}` : 'Show replies'}
              </button>
            </div>
            {open === d.id && (
              <div className="pl-4 border-l-2 border-[var(--color-action-soft)] space-y-3">
                {replies.loading ? <Loading /> : !replies.data?.length ? <p className="text-sm text-[var(--color-neutral-500)]">No replies yet.</p> : replies.data.map((r) => (
                  <div key={r.id} className="text-sm"><p className="whitespace-pre-wrap">{r.body}</p><p className="text-xs text-[var(--color-neutral-500)]">{r.authorType === 'ADMIN' ? 'Committee' : 'Resident'} · {when(r.createdAt)}
                    <button className="ml-3 hover:underline" onClick={() => report(d.id, r.id)}>Report</button>
                    {manage && <button className="ml-3 hover:underline" onClick={() => {
                      if (!window.confirm('Remove this reply? Nobody will see it any more.')) return;
                      run(`q${r.id}`, async () => { await api.delete(`${base}/admin/discussions/${d.id}/replies/${r.id}`); await replies.reload(); });
                    }}>Remove</button>}
                  </p></div>
                ))}
                {canPost && !closed && (
                  <form className="flex gap-2" onSubmit={(e) => {
                    e.preventDefault();
                    if (!replyText.trim()) return;
                    run('reply', async () => { await api.post(`${base}/discussions/${d.id}/replies`, { body: replyText.trim() }); setReplyText(''); await replies.reload(); });
                  }}>
                    <input className={inputCls} placeholder="Write a reply" value={replyText} onChange={(e) => setReplyText(e.target.value)} />
                    <Button type="submit" size="sm" isLoading={busy === 'reply'}>Reply</Button>
                  </form>
                )}
              </div>
            )}
          </Card>
        );
      })}
    </div>
  );
};

const SUBTITLES: Record<Tab, string> = {
  notices: 'Society-wide notices, newest first.',
  meetings: 'Upcoming meetings, RSVPs and past minutes.',
  polls: 'One vote per flat: if someone in your flat already voted, it counts for the flat.',
  discussions: 'Threads from residents and the committee.',
};

export const Community: React.FC = () => {
  const { role, userType } = useAuth();
  const resident = userType === 'RESIDENT' || role === 'RESIDENT';
  const manage = canManageCommunity(role);
  const [tab, setTab] = useState<Tab>(new URLSearchParams(window.location.search).get('tab') === 'discussions' ? 'discussions' : 'notices');
  return (
    <div className="space-y-5">
      <PageHeader
        eyebrow={`Community · ${resident ? 'Resident' : 'Admin'}`}
        title={{ notices: 'Notice board', meetings: 'Meetings', polls: 'Polls', discussions: 'Discussions' }[tab]}
        subtitle={SUBTITLES[tab]}
        actions={!resident && !manage ? <Pill tone="blue">Read only</Pill> : undefined}
      />
      <Segmented value={tab} onChange={setTab} options={[['notices', 'Notices'], ['meetings', 'Meetings'], ['polls', 'Polls'], ['discussions', 'Discussions']]} className="w-full sm:w-fit sm:min-w-[480px] overflow-x-auto" />
      <div key={tab} className="al-page grid gap-4">
        {tab === 'notices' && <Notices manage={manage} resident={resident} />}
        {tab === 'meetings' && <Meetings manage={manage} resident={resident} />}
        {tab === 'polls' && <Polls manage={manage} resident={resident} />}
        {tab === 'discussions' && <Discussions manage={manage} canPost={resident || (canWrite(role) && manage)} />}
      </div>
    </div>
  );
};
