import React, { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ComplaintDetail, StatusPill, type Complaint } from '../../components/helpdesk/ComplaintDetail';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Panel, ReasonDialog, Table, Td, Th } from '../../components/ui/Kit';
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

const NewComplaint: React.FC<{ onCreated: () => Promise<void> }> = ({ onCreated }) => {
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
    <Panel title="Raise a complaint">
      <form onSubmit={submit} className="space-y-4 max-w-xl">
        {error && <Alert>{error}</Alert>}
        {done && <Alert kind="success">{done}</Alert>}
        {categories.data && categories.data.length === 0 && (
          <Alert kind="warning">Your committee has not set up complaint categories yet, so complaints cannot be raised. Please ask them to add some.</Alert>
        )}
        <Field label="Category">
          <select className={inputCls} value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">{categories.loading ? 'Loading...' : 'Choose a category'}</option>
            {(categories.data ?? []).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
        </Field>
        <Field label="Title"><input className={inputCls} value={title} onChange={(e) => setTitle(e.target.value)} /></Field>
        <Field label="Description"><textarea className={inputCls} rows={4} value={description} onChange={(e) => setDescription(e.target.value)} /></Field>
        <Field label={`Photos (up to ${MAX_FILES}, 5 MB each)`}>
          <input type="file" accept={ALLOWED.join(',')} multiple onChange={(e) => { pick(e.target.files); e.target.value = ''; }} className="text-sm" />
        </Field>
        {files.length > 0 && (
          <ul className="text-sm space-y-1">
            {files.map((f, i) => (
              <li key={i} className="flex gap-3 items-center">
                <span>{f.name}</span>
                <button type="button" className="text-red-600 text-xs" onClick={() => setFiles(files.filter((_, j) => j !== i))}>Remove</button>
              </li>
            ))}
          </ul>
        )}
        <Button type="submit" isLoading={!!busy}>{busy || 'Submit complaint'}</Button>
      </form>
    </Panel>
  );
};

export const ResidentComplaints: React.FC = () => {
  const { complaintId } = useParams<{ complaintId?: string }>();
  const navigate = useNavigate();
  const list = useLoad(async () => (await api.get<Complaint[]>(`${base}/complaints`)).data);
  const [reopening, setReopening] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

  if (complaintId) {
    const c = list.data?.find((x) => x.id === complaintId);
    return (
      <Panel title="Complaint" actions={<Link className="text-sm text-[var(--color-primary-600)]" to="/resident/complaints">Back to my complaints</Link>}>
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

  return (
    <div className="space-y-6">
      <NewComplaint onCreated={list.reload} />
      <Panel title="My complaints">
        {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>You have not raised any complaints.</Empty> : (
          <Table head={<><Th>Ticket</Th><Th>Title</Th><Th>Status</Th><Th>Raised</Th></>}>
            {list.data.map((c) => (
              <tr key={c.id} className="cursor-pointer hover:bg-[var(--color-neutral-50)]" onClick={() => navigate(`/resident/complaints/${c.id}`)}>
                <Td mono>{c.ticketId ?? c.id.slice(0, 8)}</Td>
                <Td><Link to={`/resident/complaints/${c.id}`} className="text-[var(--color-primary-600)] hover:underline" onClick={(e) => e.stopPropagation()}>{c.title}</Link></Td>
                <Td><StatusPill status={c.status} /></Td>
                <Td>{new Date(c.createdAt).toLocaleDateString('en-IN')}</Td>
              </tr>
            ))}
          </Table>
        )}
      </Panel>
    </div>
  );
};
