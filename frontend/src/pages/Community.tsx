import React, { useState } from 'react';
import { Button } from '../components/ui/Button';
import { Alert, Empty, Field, Loading, Panel, Pill, Tabs } from '../components/ui/Kit';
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
interface Meeting { id: string; title: string; scheduledAt: string; venue?: string | null; agenda?: string | null; hasMinutes?: boolean }
interface PollOption { id: string; text: string; votes?: number | null }
interface Poll { id: string; title: string; description?: string | null; open: boolean; hasVoted: boolean; expiresAt?: string | null; totalVotes?: number | null; options: PollOption[] }
interface Discussion { id: string; title: string; body: string; pinned?: boolean; isPinned?: boolean; closed?: boolean; isClosed?: boolean; authorType?: string; createdAt?: string }
interface Reply { id: string; body: string; authorType?: string; createdAt?: string }

const when = (s?: string | null) => (s ? new Date(s).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '');
const Card: React.FC<{ children: React.ReactNode }> = ({ children }) => <div className="p-4 border border-[var(--color-neutral-200)] rounded-lg space-y-2">{children}</div>;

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
        <form onSubmit={create} className="space-y-3 border-b border-[var(--color-neutral-200)] pb-4">
          <h3 className="font-semibold">Post a notice</h3>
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
        </form>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No notices right now.</Empty> : list.data.map((n) => (
        <Card key={n.id}>
          <div className="flex flex-wrap justify-between gap-2">
            <h3 className="font-semibold text-lg flex items-center gap-2">{n.title}{(n.urgent ?? n.isUrgent) && <Pill tone="red">Urgent</Pill>}</h3>
            <div className="flex gap-2">
              {resident && (acked.has(n.id) ? <Pill tone="green">Seen</Pill> : <Button size="sm" variant="secondary" isLoading={busy === n.id} onClick={() => act(n.id, 'ack')}>Mark as seen</Button>)}
              {manage && <Button size="sm" variant="ghost" isLoading={busy === n.id} onClick={() => act(n.id, 'archive')}>Take down</Button>}
            </div>
          </div>
          <p className="text-xs text-[var(--color-neutral-500)]">{when(n.createdAt)}{n.expiryDate ? ` · until ${new Date(n.expiryDate).toLocaleDateString('en-IN')}` : ''}</p>
          <p className="whitespace-pre-wrap text-[var(--color-neutral-700)]">{n.body}</p>
        </Card>
      ))}
    </div>
  );
};

const Meetings: React.FC<{ manage: boolean; resident: boolean }> = ({ manage, resident }) => {
  const list = useLoad(async () => (await api.get<Meeting[]>(`${base}/meetings`)).data);
  const [form, setForm] = useState({ title: '', at: '', venue: '', agenda: '' });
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
    run('create', async () => {
      await api.post(`${base}/admin/meetings`, {
        title: form.title.trim(),
        scheduledAt: new Date(form.at).toISOString(),
        venue: form.venue.trim() || null,
        agenda: form.agenda.trim() || null,
      });
      setForm({ title: '', at: '', venue: '', agenda: '' });
      setMsg({ kind: 'success', text: 'Meeting scheduled.' });
      await list.reload();
    }, 'Could not schedule the meeting.');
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
        <form onSubmit={schedule} className="space-y-3 border-b border-[var(--color-neutral-200)] pb-4">
          <h3 className="font-semibold">Schedule a meeting</h3>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Title"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></Field>
            <Field label="Date and time"><input type="datetime-local" className={inputCls} value={form.at} onChange={(e) => setForm({ ...form, at: e.target.value })} /></Field>
            <Field label="Venue"><input className={inputCls} value={form.venue} onChange={(e) => setForm({ ...form, venue: e.target.value })} /></Field>
          </div>
          <Field label="Agenda"><textarea className={inputCls} rows={2} value={form.agenda} onChange={(e) => setForm({ ...form, agenda: e.target.value })} /></Field>
          <Button type="submit" isLoading={busy === 'create'}>Schedule</Button>
        </form>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No meetings yet.</Empty> : list.data.map((m) => {
        const upcoming = new Date(m.scheduledAt).getTime() > now;
        return (
          <Card key={m.id}>
            <div className="flex flex-wrap justify-between gap-2">
              <h3 className="font-semibold text-lg">{m.title}</h3>
              <Pill tone={upcoming ? 'blue' : 'grey'}>{upcoming ? 'Upcoming' : 'Held'}</Pill>
            </div>
            <p className="text-sm text-[var(--color-neutral-500)]">{when(m.scheduledAt)}{m.venue ? ` · ${m.venue}` : ''}</p>
            {m.agenda && <p className="whitespace-pre-wrap text-[var(--color-neutral-700)]">{m.agenda}</p>}
            <div className="flex flex-wrap gap-2 items-center">
              {m.hasMinutes && <Button size="sm" variant="secondary" isLoading={busy === `v${m.id}`} onClick={() => viewMinutes(m)}>View minutes</Button>}
              {manage && !upcoming && (
                <label className="text-sm text-[var(--color-primary-600)] cursor-pointer">
                  {busy === m.id ? 'Uploading...' : m.hasMinutes ? 'Replace minutes (PDF)' : 'Upload minutes (PDF)'}
                  <input type="file" accept="application/pdf" className="hidden" disabled={busy === m.id} onChange={(e) => { uploadMinutes(m, e.target.files?.[0]); e.target.value = ''; }} />
                </label>
              )}
              {resident && upcoming && (['ATTENDING', 'NOT_ATTENDING', 'MAYBE'] as const).map((r) => (
                <Button key={r} size="sm" variant={rsvp[m.id] === r ? 'primary' : 'secondary'} isLoading={busy === `r${m.id}${r}`}
                  onClick={() => run(`r${m.id}${r}`, async () => { await api.post(`${base}/resident/meetings/${m.id}/rsvp`, { response: r }); setRsvp({ ...rsvp, [m.id]: r }); }, 'Could not save your reply.')}>
                  {r === 'ATTENDING' ? 'Attending' : r === 'NOT_ATTENDING' ? 'Not attending' : 'Maybe'}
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
      {resident && <p className="text-sm text-[var(--color-neutral-600)]">One vote per flat. If someone in your flat already voted, the vote counts for the flat.</p>}
      {manage && (
        <form onSubmit={create} className="space-y-3 border-b border-[var(--color-neutral-200)] pb-4">
          <h3 className="font-semibold">Create a poll</h3>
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
        </form>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No polls yet.</Empty> : list.data.map((p) => {
        const results = p.totalVotes != null;
        const canVote = resident && p.open && !p.hasVoted;
        return (
          <Card key={p.id}>
            <div className="flex flex-wrap justify-between gap-2">
              <h3 className="font-semibold text-lg">{p.title}</h3>
              <div className="flex gap-2 items-center">
                {p.hasVoted && <Pill tone="green">Your flat voted</Pill>}
                <Pill tone={p.open ? 'blue' : 'grey'}>{p.open ? (p.expiresAt ? `Open until ${when(p.expiresAt)}` : 'Open') : 'Closed'}</Pill>
                {manage && p.open && <Button size="sm" variant="ghost" isLoading={busy === `c${p.id}`} onClick={() => run(`c${p.id}`, async () => { await api.post(`${base}/admin/polls/${p.id}/close`); await list.reload(); }, 'Could not close the poll.')}>Close poll</Button>}
              </div>
            </div>
            {p.description && <p className="text-[var(--color-neutral-700)]">{p.description}</p>}
            <div className="space-y-2">
              {p.options.map((o) => {
                const pct = results && p.totalVotes ? Math.round(((o.votes ?? 0) * 100) / p.totalVotes) : 0;
                return canVote ? (
                  <label key={o.id} className="flex items-center gap-2 text-sm">
                    <input type="radio" name={`poll-${p.id}`} checked={choice[p.id] === o.id} onChange={() => setChoice({ ...choice, [p.id]: o.id })} /> {o.text}
                  </label>
                ) : (
                  <div key={o.id} className="text-sm">
                    <div className="flex justify-between"><span>{o.text}</span>{results && <span>{o.votes ?? 0} ({pct}%)</span>}</div>
                    {results && <div className="h-2 bg-[var(--color-neutral-100)] rounded"><div className="h-2 bg-[var(--color-primary-500)] rounded" style={{ width: `${pct}%` }} /></div>}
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
  const [busy, setBusy] = useState('');

  const run = async (key: string, fn: () => Promise<void>) => {
    setBusy(key);
    setMsg('');
    try {
      await fn();
    } catch (err) {
      setMsg(apiMessage(err, 'That did not work.'));
    } finally {
      setBusy('');
    }
  };

  return (
    <div className="space-y-4">
      {msg && <Alert>{msg}</Alert>}
      {canPost && !starting && <Button size="sm" variant="secondary" onClick={() => setStarting(true)}>Start a discussion</Button>}
      {starting && (
        <form className="space-y-3 border-b border-[var(--color-neutral-200)] pb-4" onSubmit={(e) => {
          e.preventDefault();
          if (!form.title.trim() || !form.body.trim()) return setMsg('Add a title and some text.');
          run('create', async () => { await api.post(`${base}/discussions`, { title: form.title.trim(), body: form.body.trim() }); setForm({ title: '', body: '' }); setStarting(false); await list.reload(); });
        }}>
          <Field label="Title"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></Field>
          <Field label="What do you want to discuss?"><textarea className={inputCls} rows={3} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} /></Field>
          <div className="flex gap-2"><Button type="submit" isLoading={busy === 'create'}>Post</Button><Button type="button" variant="ghost" onClick={() => setStarting(false)}>Cancel</Button></div>
        </form>
      )}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No discussions yet.</Empty> : list.data.map((d) => {
        const pinned = d.pinned ?? d.isPinned;
        const closed = d.closed ?? d.isClosed;
        return (
          <Card key={d.id}>
            <div className="flex flex-wrap justify-between gap-2">
              <h3 className="font-semibold text-lg flex items-center gap-2">{d.title}{pinned && <Pill tone="blue">Pinned</Pill>}{closed && <Pill>Closed</Pill>}</h3>
              {manage && (
                <div className="flex gap-2">
                  <Button size="sm" variant="ghost" isLoading={busy === `p${d.id}`} onClick={() => run(`p${d.id}`, async () => { await api.post(`${base}/admin/discussions/${d.id}/pin`); await list.reload(); })}>{pinned ? 'Unpin' : 'Pin'}</Button>
                  <Button size="sm" variant="ghost" isLoading={busy === `x${d.id}`} onClick={() => run(`x${d.id}`, async () => { await api.post(`${base}/admin/discussions/${d.id}/close`); await list.reload(); })}>{closed ? 'Reopen' : 'Close'}</Button>
                </div>
              )}
            </div>
            <p className="text-xs text-[var(--color-neutral-500)]">{d.authorType === 'ADMIN' ? 'Committee' : 'Resident'} · {when(d.createdAt)}</p>
            <p className="whitespace-pre-wrap text-[var(--color-neutral-700)]">{d.body}</p>
            <button className="text-sm text-[var(--color-primary-600)]" onClick={() => { setOpen(open === d.id ? null : d.id); setReplyText(''); }}>{open === d.id ? 'Hide replies' : 'Show replies'}</button>
            {open === d.id && (
              <div className="pl-4 border-l border-[var(--color-neutral-200)] space-y-2">
                {replies.loading ? <Loading /> : !replies.data?.length ? <p className="text-sm text-[var(--color-neutral-500)]">No replies yet.</p> : replies.data.map((r) => (
                  <div key={r.id} className="text-sm"><p className="whitespace-pre-wrap">{r.body}</p><p className="text-xs text-[var(--color-neutral-500)]">{r.authorType === 'ADMIN' ? 'Committee' : 'Resident'} · {when(r.createdAt)}</p></div>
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

export const Community: React.FC = () => {
  const { role, userType } = useAuth();
  const resident = userType === 'RESIDENT' || role === 'RESIDENT';
  const manage = canManageCommunity(role);
  const [tab, setTab] = useState<Tab>('notices');
  return (
    <Panel title="Community" actions={!resident && !manage ? <Pill tone="blue">Read only</Pill> : undefined}>
      <Tabs value={tab} onChange={setTab} tabs={[['notices', 'Notices'], ['meetings', 'Meetings'], ['polls', 'Polls'], ['discussions', 'Discussions']]} />
      {tab === 'notices' && <Notices manage={manage} resident={resident} />}
      {tab === 'meetings' && <Meetings manage={manage} resident={resident} />}
      {tab === 'polls' && <Polls manage={manage} resident={resident} />}
      {tab === 'discussions' && <Discussions manage={manage} canPost={resident || (canWrite(role) && manage)} />}
    </Panel>
  );
};

