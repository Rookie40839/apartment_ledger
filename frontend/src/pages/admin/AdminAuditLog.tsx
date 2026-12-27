import React, { useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { ShieldAlert } from 'lucide-react';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Panel, Pill, Table, Td, Th } from '../../components/ui/Kit';
import { inputCls } from '../../components/ui/styles';
import { useLoad } from '../../hooks/useLoad';
import api from '../../services/api';

/**
 * WB3 (FT3 parity): the society's audit log with the same module and date filters as Android.
 * Read-only for every role; the society comes from the JWT (GET /admin/audit).
 */

interface AuditRow {
  id: string;
  actorId?: string | null;
  actorType?: string | null;
  actorRole?: string | null;
  module?: string | null;
  action?: string | null;
  recordType?: string | null;
  recordId?: string | null;
  aptCode?: string | null;
  oldValue?: string | null;
  newValue?: string | null;
  isEnhanced?: boolean;
  enhanced?: boolean;
  createdAt: string;
}

/** The modules the server's @Auditable actions record (same list as mobile's audit_log_screen.dart). */
const MODULES: ReadonlyArray<readonly [string, string]> = [
  ['', 'All modules'],
  ['ACCOUNTING', 'Accounting'],
  ['COMMUNITY', 'Community'],
  ['HELPDESK', 'Helpdesk'],
  ['DOCUMENTS', 'Documents'],
  ['AUTH', 'Sign-in'],
  ['ACCOUNT', 'Account'],
  ['PEOPLE', 'Flats and invites'],
  ['SETTINGS', 'Settings'],
  ['PLATFORM', 'Platform'],
];

const PAGE_SIZE = 50;
const empty = { module: '', action: '', from: '', to: '' };

export const AdminAuditLog: React.FC = () => {
  const [draft, setDraft] = useState(empty);
  const [filter, setFilter] = useState(empty);
  const [page, setPage] = useState(0);
  const [formError, setFormError] = useState('');

  const logs = useLoad(async () => {
    const params: Record<string, string | number> = { page, size: PAGE_SIZE };
    if (filter.module) params.module = filter.module;
    if (filter.action.trim()) params.action = filter.action.trim();
    if (filter.from) params.from = filter.from;
    if (filter.to) params.to = filter.to;
    const res = await api.get<AuditRow[]>('/admin/audit', { params });
    // X-Total-Count is readable when the app and API share an origin (production); otherwise null.
    const total = Number(res.headers['x-total-count']);
    return { rows: res.data, total: Number.isFinite(total) && res.headers['x-total-count'] != null ? total : null };
  }, [filter, page]);

  const apply = (e: React.FormEvent) => {
    e.preventDefault();
    if (draft.from && draft.to && draft.from > draft.to) {
      setFormError('The "from" date must not be after the "to" date.');
      return;
    }
    setFormError('');
    setPage(0);
    setFilter(draft);
  };
  const clear = () => {
    setDraft(empty);
    setFilter(empty);
    setPage(0);
    setFormError('');
  };

  const rows = logs.data?.rows ?? [];
  const total = logs.data?.total ?? null;
  const hasNext = total !== null ? (page + 1) * PAGE_SIZE < total : rows.length === PAGE_SIZE;
  const filtered = filter.module || filter.action || filter.from || filter.to;

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Audit · Admin" title="Audit log" subtitle="Money, people, settings and community actions: who did what, and when." actions={<Pill tone="blue">Read only</Pill>} />
    <Panel title={<span className="flex items-center gap-2"><ShieldAlert className="text-[var(--color-action)]" size={18} /> Filters</span>}>
      <form onSubmit={apply} className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5 items-end">
        <Field label="Module">
          <select className={inputCls} value={draft.module} onChange={(e) => setDraft({ ...draft, module: e.target.value })}>
            {MODULES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
          </select>
        </Field>
        <Field label="Action">
          <input className={inputCls} value={draft.action} onChange={(e) => setDraft({ ...draft, action: e.target.value })} placeholder="e.g. VOID_BILL" />
        </Field>
        <Field label="From"><input type="date" className={inputCls} value={draft.from} onChange={(e) => setDraft({ ...draft, from: e.target.value })} /></Field>
        <Field label="To"><input type="date" className={inputCls} value={draft.to} onChange={(e) => setDraft({ ...draft, to: e.target.value })} /></Field>
        <div className="flex gap-2">
          <Button type="submit">Apply</Button>
          {filtered && <Button type="button" variant="secondary" onClick={clear}>Clear</Button>}
        </div>
      </form>
      {formError && <Alert>{formError}</Alert>}
      {logs.error && <Alert>{logs.error}</Alert>}
      {logs.loading ? <Loading /> : rows.length === 0 ? <Empty>{filtered ? 'No entries match these filters.' : 'No audit entries yet.'}</Empty> : (
        <Table head={<><Th>Time</Th><Th>Actor</Th><Th>Module</Th><Th>Action</Th><Th>Details</Th></>}>
          {rows.map((log) => (
            <tr key={log.id}>
              <Td className="whitespace-nowrap">{new Date(log.createdAt).toLocaleString('en-IN')}</Td>
              <Td>
                <span className="font-medium">{log.actorRole || log.actorType || '-'}</span>
                {log.actorId && <span className="block text-xs text-[var(--color-neutral-500)]">{log.actorId.slice(0, 8)}</span>}
              </Td>
              <Td><Pill tone="blue">{log.module ?? '-'}</Pill></Td>
              <Td className="font-medium">{log.action}</Td>
              <Td className="max-w-xs">
                {log.isEnhanced || log.enhanced ? (
                  <span className="text-xs block">
                    {log.recordType}
                    {log.newValue && <span className="text-green-700 block break-words">{log.newValue}</span>}
                    {log.oldValue && <span className="text-[var(--color-danger)] block truncate">Old: {log.oldValue}</span>}
                  </span>
                ) : (
                  <span className="text-xs">{log.recordType ?? ''}{log.aptCode ? ` · ${log.aptCode}` : ''}</span>
                )}
              </Td>
            </tr>
          ))}
        </Table>
      )}
      <div className="flex items-center justify-between text-sm">
        <span className="text-[var(--color-neutral-500)]">
          Page {page + 1}{total !== null && ` of ${Math.max(1, Math.ceil(total / PAGE_SIZE))} (${total} entries)`}
        </span>
        <div className="flex gap-2">
          <Button variant="secondary" size="sm" disabled={page === 0 || logs.loading} onClick={() => setPage(page - 1)}>Previous</Button>
          <Button variant="secondary" size="sm" disabled={!hasNext || logs.loading} onClick={() => setPage(page + 1)}>Next</Button>
        </div>
      </div>
    </Panel>
    </div>
  );
};
