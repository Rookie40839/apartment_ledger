import React, { useState } from 'react';
import { PageHeader, StatTile } from '../../components/ui/Design';
import { CountUp } from '../../components/ui/motion';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ComplaintDetail, StatusPill, type Complaint } from '../../components/helpdesk/ComplaintDetail';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Pager, Panel, Pill, ReasonDialog, Table, Td, Th } from '../../components/ui/Kit';
import { inputCls } from '../../components/ui/styles';
import { useAuth } from '../../contexts/AuthContext';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import type { Page } from '../../services/paging';
import { ComplaintCategories } from './ComplaintCategories';
import { canWorkHelpdesk, nextStatuses, statusNeedsNote } from '../../services/permissions';

/** WB3: helpdesk for staff. Detail with timeline and photos; admins assign and move status (FX7). */

const base = '/admin/helpdesk';

interface Assignee {
  id: string;
  fullName: string;
  role: string;
}

interface Analytics {
  totalComplaints: number;
  openComplaints: number;
  resolvedComplaints: number;
  closedComplaints: number;
  averageResolutionTimeHours?: number | null;
}

const resolutionLabel = (h?: number | null) => (h == null ? '-' : h >= 24 ? `${(h / 24).toFixed(1)} days` : `${Math.round(h)} hours`);

const Detail: React.FC<{ complaint: Complaint; admin: boolean; assignees: Assignee[]; onChanged: () => Promise<void> }> = ({ complaint, admin, assignees, onChanged }) => {
  const [move, setMove] = useState<{ status: string; label: string } | null>(null);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');
  const [reloadKey, setReloadKey] = useState(0);

  const changeStatus = async (status: string, note: string | null) => {
    await api.post(`${base}/complaints/${complaint.id}/status`, { status, note });
    await onChanged();
    setReloadKey((k) => k + 1);
  };

  const quickMove = async (status: string) => {
    setBusy(status);
    setError('');
    try {
      await changeStatus(status, null);
    } catch (e) {
      setError(apiMessage(e, 'Could not change the status.'));
    } finally {
      setBusy('');
    }
  };

  const assign = async (adminId: string) => {
    setBusy('assign');
    setError('');
    try {
      await api.post(`${base}/complaints/${complaint.id}/assign`, { adminId: adminId || null });
      await onChanged();
      setReloadKey((k) => k + 1);
    } catch (e) {
      setError(apiMessage(e, 'Could not assign the complaint.'));
    } finally {
      setBusy('');
    }
  };

  const actions = admin ? (
    <div className="space-y-3 rounded-lg bg-[var(--color-neutral-50)] p-4">
      {error && <Alert>{error}</Alert>}
      <div className="flex flex-wrap items-end gap-3">
        <Field label="Assigned to">
          <select className={inputCls} value={complaint.assignedTo ?? ''} disabled={busy === 'assign'} onChange={(e) => assign(e.target.value)}>
            <option value="">Nobody</option>
            {assignees.map((a) => <option key={a.id} value={a.id}>{a.fullName} ({a.role.toLowerCase().replace('_', ' ')})</option>)}
          </select>
        </Field>
        {nextStatuses(complaint.status).map(([status, label]) => (
          <Button
            key={status}
            size="sm"
            variant={status === 'CLOSED' ? 'danger' : status === 'OPEN' ? 'secondary' : 'primary'}
            isLoading={busy === status}
            disabled={!!busy}
            onClick={() => (statusNeedsNote(complaint.status, status) ? setMove({ status, label }) : quickMove(status))}
          >
            {label}
          </Button>
        ))}
        {complaint.status === 'CLOSED' && <p className="text-sm text-[var(--color-neutral-500)]">Closed. Only the resident can reopen it, within 7 days.</p>}
      </div>
    </div>
  ) : (
    <Pill tone="blue">Read only</Pill>
  );

  return (
    <>
      <ComplaintDetail base={base} complaint={complaint} canComment={admin} actions={actions} reloadKey={reloadKey} />
      <ReasonDialog
        open={!!move}
        title={move?.label ?? ''}
        label={move?.status === 'RESOLVED' ? 'What was done' : 'Why close it without working on it'}
        confirmText={move?.label ?? 'Save'}
        danger={move?.status === 'CLOSED'}
        onClose={() => setMove(null)}
        onConfirm={(note) => orThrowMessage(changeStatus(move!.status, note))}
      />
    </>
  );
};

export const AdminHelpdesk: React.FC = () => {
  const { role } = useAuth();
  const admin = canWorkHelpdesk(role);
  const { complaintId } = useParams<{ complaintId?: string }>();
  const navigate = useNavigate();
  const [filter, setFilter] = useState('ACTIVE');

  const [page, setPage] = useState(0);
  // One complaint is open, or the list is: only what is on screen is loaded.
  const list = useLoad(async () => (complaintId ? null : (await api.get<Page<Complaint>>(`${base}/complaints/page`, {
    params: { status: filter === 'ALL' ? undefined : filter, page },
  })).data), [complaintId, filter, page]);
  const one = useLoad(async () => (complaintId ? (await api.get<Complaint>(`${base}/complaints/${complaintId}`)).data : null), [complaintId]);
  const analytics = useLoad(async () => (await api.get<Analytics>(`${base}/analytics`)).data);
  const assignees = useLoad(async () => (admin ? (await api.get<Assignee[]>(`${base}/assignees`)).data : []), [admin]);

  const refresh = async () => {
    await Promise.all([complaintId ? one.reload() : list.reload(), analytics.reload()]);
  };

  const selected = one.data?.id === complaintId ? one.data : undefined;
  const nameOf = (id?: string | null) => (id ? assignees.data?.find((a) => a.id === id)?.fullName ?? 'Someone' : '-');
  const shown = list.data?.items ?? [];

  if (complaintId) {
    return (
      <Panel title="Complaint" actions={<Link className="text-sm text-[var(--color-primary-600)]" to="/admin/helpdesk">Back to all complaints</Link>}>
        {assignees.error && <Alert>The list of people to assign did not load: {assignees.error} <button type="button" className="font-semibold underline" onClick={assignees.reload}>Try again</button></Alert>}
        {one.loading && !selected ? <Loading /> : one.error ? <Alert>{one.error}</Alert> : !selected ? (
          <Alert kind="warning">This complaint is no longer available.</Alert>
        ) : (
          <Detail complaint={selected} admin={admin} assignees={assignees.data ?? []} onChanged={refresh} />
        )}
      </Panel>
    );
  }

  const a = analytics.data;
  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Helpdesk · Admin" title="Helpdesk" subtitle="Every society complaint. Apt code on every ticket." />
      {a && (
        <div className="grid gap-3 grid-cols-2 md:grid-cols-5">
          <StatTile i={0} label="Total" value={<CountUp value={a.totalComplaints} />} />
          <StatTile i={1} label="Open" tone={a.openComplaints > 0 ? 'amber' : 'default'} value={<CountUp value={a.openComplaints} />} />
          <StatTile i={2} label="Resolved" tone="green" value={<CountUp value={a.resolvedComplaints} />} />
          <StatTile i={3} label="Closed" value={<CountUp value={a.closedComplaints} />} />
          <StatTile i={4} label="Average time to resolve" value={resolutionLabel(a.averageResolutionTimeHours)} />
        </div>
      )}
    <Panel title="Tickets">
      <div className="max-w-xs">
        <Field label="Show">
          <select className={inputCls} value={filter} onChange={(e) => { setFilter(e.target.value); setPage(0); }}>
            <option value="ACTIVE">Open and in progress</option>
            <option value="RESOLVED">Resolved</option>
            <option value="CLOSED">Closed</option>
            <option value="ALL">All</option>
          </select>
        </Field>
      </div>
      {list.loading && !list.data ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !shown.length ? <Empty>No complaints here.</Empty> : (
        <>
        <Table head={<><Th>Ticket</Th><Th>Flat</Th><Th>Title</Th><Th>Status</Th><Th>Assigned to</Th><Th>Raised</Th></>}>
          {shown.map((c) => (
            <tr key={c.id} className="cursor-pointer hover:bg-[var(--color-page)]/60" onClick={() => navigate(`/admin/helpdesk/${c.id}`)}>
              <Td mono>{c.ticketId ?? c.id.slice(0, 8)}</Td>
              <Td>{c.aptCode ?? '-'}</Td>
              <Td><Link to={`/admin/helpdesk/${c.id}`} className="text-[var(--color-primary-600)] hover:underline" onClick={(e) => e.stopPropagation()}>{c.title}</Link></Td>
              <Td><StatusPill status={c.status} /></Td>
              <Td>{nameOf(c.assignedTo)}</Td>
              <Td>{new Date(c.createdAt).toLocaleDateString('en-IN')}</Td>
            </tr>
          ))}
        </Table>
        <Pager page={list.data} busy={list.loading} onPage={setPage} />
        </>
      )}
    </Panel>
    {admin && <ComplaintCategories />}
    </div>
  );
};
