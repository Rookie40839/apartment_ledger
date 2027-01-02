import React, { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ComplaintDetail, StatusPill, type Complaint } from '../../components/helpdesk/ComplaintDetail';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Panel, ReasonDialog } from '../../components/ui/Kit';
import { Camera, CheckCircle2, ChevronRight } from 'lucide-react';
import { Chips, PageHeader, Surface } from '../../components/ui/Design';
import { Entrance } from '../../components/ui/motion';
import { useMe } from '../../hooks/useMe';
import { inputCls } from '../../components/ui/styles';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { putPresigned } from '../../services/files';
import { canReopen } from '../../services/permissions';

/** WB3: resident helpdesk with photos (presigned upload), detail with timeline, and reopen within 7 days. */

const base = '/resident/helpdesk';
const MAX_FILES = 3;
const MAX_BYTES = 5 * 1024 * 1024; // DocumentService.MAX_FILE_SIZE_BYTES
const ALLOWED = ['image/jpeg', 'image/png', 'image/webp', 'application/pdf'];

const NewComplaint: React.FC<{ onCreated: () => Promise<void>; aptCode?: string | null }> = ({ onCreated, aptCode }) => {
  const categories = useLoad(async () => (await api.get<{ id: string; name: string }[]>(`${base}/categories`)).data);
  const [categoryId, setCategoryId] = useState('');
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [files, setFiles] = useState<File[]>([]);
  const [error, setError] = useState('');
  const [done, setDone] = useState('');
  const [busy, setBusy] = useState('');

  const pick = (list: FileList | null) => {
    setError('');
    const chosen = [...files, ...Array.from(list ?? [])];
    if (chosen.length > MAX_FILES) return setError(`You can attach up to ${MAX_FILES} files.`);
    const bad = chosen.find((f) => !ALLOWED.includes(f.type));
    if (bad) return setError(`${bad.name}: only JPG, PNG, WebP photos or PDF.`);
    const big = chosen.find((f) => f.size > MAX_BYTES);
    if (big) return setError(`${big.name} is larger than 5 MB.`);
    setFiles(chosen);
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!categoryId) return setError('Choose a category.');
    if (!title.trim() || !description.trim()) return setError('Add a title and a description.');
    setError('');
    setDone('');
    try {
      const attachmentKeys: string[] = [];
      for (const [i, f] of files.entries()) {
        setBusy(`Uploading photo ${i + 1} of ${files.length}...`);
        const target = (await api.get<{ url: string; s3Key: string }>(`${base}/attachments/upload-url`, {
          params: { fileName: f.name, contentType: f.type, sizeBytes: f.size },
        })).data;
        await putPresigned(target.url, f, f.type);
        attachmentKeys.push(target.s3Key);
      }
      setBusy('Sending...');
      await api.post(`${base}/complaints`, { categoryId, title: title.trim(), description: description.trim(), attachmentKeys });
      setTitle('');
      setDescription('');
      setFiles([]);
      setDone('Complaint raised. The committee has been told.');
      await onCreated();
    } catch (err) {
      setError(apiMessage(err, 'Could not raise the complaint.'));
    } finally {
      setBusy('');
    }
  };

  return (
    <form onSubmit={submit} className="space-y-4" noValidate>
      {error && <Alert>{error}</Alert>}
      {done && <Alert kind="success">{done}</Alert>}
      {categories.error && <Alert>{categories.error} <button type="button" className="font-semibold underline" onClick={categories.reload}>Try again</button></Alert>}
      {categories.data && categories.data.length === 0 && (
        <Alert kind="warning">Your committee has not set up complaint categories yet, so complaints cannot be raised. Please ask them to add some.</Alert>
      )}
      <Surface className="space-y-4">
        <Field label="Category">
          <select className={inputCls} value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">{categories.loading ? 'Loading...' : 'Choose one'}</option>
            {(categories.data ?? []).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
        </Field>
        <Field label={`Title (${title.length}/100)`}>
          <input className={inputCls} value={title} maxLength={100} placeholder="What is happening?" onChange={(e) => setTitle(e.target.value)} />
        </Field>
        <Field label={`Description (${description.length} characters)`}>
          <textarea className={inputCls} rows={4} value={description} placeholder="Where, when, and what you noticed" onChange={(e) => setDescription(e.target.value)} />
        </Field>
      </Surface>
      <Surface>
        <div className="flex items-start justify-between gap-3">
          <div>
            <p className="text-[15px] font-semibold">Photos</p>
            <p className="text-xs text-[var(--color-text-muted)]">JPG, PNG, WebP or PDF · up to {MAX_FILES} files, 5 MB each</p>
          </div>
          <span className="h-6 px-2.5 rounded-full bg-[var(--color-page)] mono text-xs grid place-items-center">{files.length}/{MAX_FILES}</span>
        </div>
        <label className="mt-3 flex items-center gap-2.5 h-12 px-4 rounded-[var(--radius-button)] border border-[var(--color-border)] bg-[var(--color-page)]/60 text-sm text-[var(--color-text-muted)] cursor-pointer hover:bg-[var(--color-page)]">
          <Camera size={18} aria-hidden="true" />
          Click to add a photo
          <input type="file" accept={ALLOWED.join(',')} multiple onChange={(e) => { pick(e.target.files); e.target.value = ''; }} className="sr-only" />
        </label>
        {files.length > 0 && (
          <ul className="mt-3 text-sm space-y-1.5">
            {files.map((f, i) => (
              <li key={i} className="flex gap-3 items-center justify-between">
                <span className="truncate">{f.name}</span>
                <button type="button" className="text-[var(--color-danger)] text-xs font-semibold" onClick={() => setFiles(files.filter((_, j) => j !== i))}>Remove</button>
              </li>
            ))}
          </ul>
        )}
      </Surface>
      {aptCode && (
        <p className="flex items-start gap-2 p-3 rounded-[var(--radius-button)] bg-[var(--color-action-soft)] border border-[#B3D4C2] text-[13px] text-[var(--color-forest)]">
          <CheckCircle2 size={17} className="shrink-0 mt-px" aria-hidden="true" />
          <span>Your apartment code <span className="mono font-semibold">{aptCode}</span> is attached to this ticket automatically.</span>
        </p>
      )}
      <Button type="submit" className="w-full" isLoading={!!busy}>{busy || 'Submit complaint'}</Button>
    </form>
  );
};

type Filter = 'ALL' | 'OPEN' | 'IN_PROGRESS' | 'RESOLVED';
const FILTERS: ReadonlyArray<readonly [Filter, string]> = [['ALL', 'All'], ['OPEN', 'Open'], ['IN_PROGRESS', 'In progress'], ['RESOLVED', 'Resolved']];

export const ResidentComplaints: React.FC = () => {
  const { complaintId } = useParams<{ complaintId?: string }>();
  const list = useLoad(async () => (await api.get<Complaint[]>(`${base}/complaints`)).data);
  const [reopening, setReopening] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [filter, setFilter] = useState<Filter>('ALL');
  const me = useMe();

  if (complaintId) {
    const c = list.data?.find((x) => x.id === complaintId);
    return (
      <Panel title="Complaint" actions={<Link className="text-sm font-semibold text-[var(--color-action)] hover:underline" to="/resident/complaints">Back to my complaints</Link>}>
        {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !c ? <Alert kind="warning">This complaint is no longer available.</Alert> : (
          <>
            <ComplaintDetail
              base={base}
              complaint={c}
              canComment
              reloadKey={reloadKey}
              actions={
                canReopen(c.status, c.resolvedAt) ? (
                  <Button variant="secondary" onClick={() => setReopening(true)}>Not fixed? Reopen</Button>
                ) : c.status === 'RESOLVED' || c.status === 'CLOSED' ? (
                  <p className="text-sm text-[var(--color-neutral-500)]">More than 7 days since it was resolved. Raise a new complaint if the problem is back.</p>
                ) : null
              }
            />
            <ReasonDialog
              open={reopening}
              title="Reopen complaint"
              label="What is still wrong"
              confirmText="Reopen"
              onClose={() => setReopening(false)}
              onConfirm={async (note) => {
                await orThrowMessage(api.post(`${base}/complaints/${c.id}/reopen`, { note }));
                await list.reload();
                setReloadKey((k) => k + 1);
              }}
            />
          </>
        )}
      </Panel>
    );
  }

  const shown = (list.data ?? []).filter((c) => filter === 'ALL' || c.status === filter || (filter === 'RESOLVED' && c.status === 'CLOSED'));

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Helpdesk · Resident" title="Helpdesk" subtitle="Track every ticket you have raised, or tell the helpdesk what is wrong. Photos help." />
      <div className="grid gap-6 lg:grid-cols-[1.1fr_1fr] items-start">
        <section className="space-y-4 min-w-0">
          <h2 className="text-[18px] font-bold">My complaints</h2>
          <Chips value={filter} onChange={setFilter} options={FILTERS} />
          {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !shown.length ? (
            <Surface><Empty>{list.data?.length ? 'No complaints match this filter.' : 'You have not raised any complaints.'}</Empty></Surface>
          ) : (
            <ul className="space-y-3">
              {shown.map((c, i) => (
                <Entrance as="li" key={c.id} i={i}>
                  <Link to={`/resident/complaints/${c.id}`} className="card card-hover block p-4">
                    <div className="flex items-center justify-between gap-3">
                      <span className="mono text-xs text-[var(--color-text-muted)]">{c.ticketId ?? c.id.slice(0, 8)}</span>
                      <StatusPill status={c.status} />
                    </div>
                    <p className="mt-1.5 text-[16px] font-semibold text-[var(--color-text)]">{c.title}</p>
                    <div className="mt-1 flex items-center justify-between text-xs text-[var(--color-text-muted)]">
                      <span>{new Date(c.createdAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' })}</span>
                      <ChevronRight size={17} aria-hidden="true" />
                    </div>
                  </Link>
                </Entrance>
              ))}
            </ul>
          )}
        </section>
        <section className="space-y-4">
          <h2 className="text-[18px] font-bold">Raise complaint</h2>
          <NewComplaint onCreated={list.reload} aptCode={me?.aptCode} />
        </section>
      </div>
    </div>
  );
};
