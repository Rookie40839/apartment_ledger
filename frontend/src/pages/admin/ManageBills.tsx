import React, { useState } from 'react';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Pager, ReasonDialog, Table, Td, Th } from '../../components/ui/Kit';
import { Link, useSearchParams } from 'react-router-dom';
import { FilePlus2 } from 'lucide-react';
import { AptTag, Chips, PageHeader, SearchField, StatTile, Surface, FootNote } from '../../components/ui/Design';
import { CountUp } from '../../components/ui/motion';
import { compactRupees, wholeRupees } from '../../services/format';
import { StatusPill } from '../resident/MyDues';

type Filter = 'ALL' | 'PAID' | 'PENDING' | 'OVERDUE' | 'PARTIALLY_PAID';
const FILTERS: ReadonlyArray<readonly [Filter, string]> = [['ALL', 'All'], ['PAID', 'Paid'], ['PENDING', 'Pending'], ['OVERDUE', 'Overdue'], ['PARTIALLY_PAID', 'Partial']];
import { inputCls } from '../../components/ui/styles';
import { useAuth } from '../../contexts/AuthContext';
import { useDebounced } from '../../hooks/useDebounced';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import type { components } from '../../api/types';
import { rupees } from '../../services/dues';
import { toPaise } from '../../services/money';
import type { Page } from '../../services/paging';
import { canWriteAccounts, canWriteOff } from '../../services/permissions';
import { isPayable, outstandingPaise, paiseToInput, shownStatus } from '../../services/utrPayment';

type WriteOff = components['schemas']['BillWriteOffDto'];
type Summary = Required<components['schemas']['BillSummaryResponse']>;
type Kind = 'void' | 'waive' | 'writeOff' | 'reverse';

const ACTIONS: Record<Kind, { title: string; button: string; path: string; done: string; danger?: boolean }> = {
  void: { title: 'Void bill for', button: 'Void bill', path: 'void', done: 'Bill voided.', danger: true },
  waive: { title: 'Waive late fee for', button: 'Waive late fee', path: 'waive-late-fee', done: 'Late fee waived.' },
  writeOff: { title: 'Write off dues of', button: 'Write off', path: 'write-off', done: 'Dues written off.', danger: true },
  reverse: { title: 'Undo the write-off for', button: 'Undo write-off', path: 'write-off/reverse', done: 'Write-off undone. The bill is due again.' },
};

export const ManageBills: React.FC = () => {
  const { societyId, role } = useAuth();
  const write = canWriteAccounts(role);
  const [action, setAction] = useState<{ kind: Kind; bill: any } | null>(null);
  const [amount, setAmount] = useState('');
  const writeOff = canWriteOff(role);
  const writeOffs = useLoad(async () => (await api.get<WriteOff[]>('/admin/accounting/write-offs')).data);
  const [notice, setNotice] = useState('');
  const [filter, setFilter] = useState<Filter>('ALL');
  const [params] = useSearchParams(); // ?q= comes from a window on the dashboard
  const [query, setQuery] = useState(params.get('q') ?? '');
  const [month, setMonth] = useState('');

  const [page, setPage] = useState(0);
  const search = useDebounced(query.trim());

  const bills = useLoad(async () => (await api.get<Page<any>>('/admin/accounting/bills/page', {
    params: { filter, month: month || undefined, q: search || undefined, page },
  })).data, [societyId, filter, month, search, page]);
  const summary = useLoad(async () => (await api.get<Summary>('/admin/accounting/bills/summary')).data, [societyId]);

  /** A new filter starts at the first page. */
  const first = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };

  const { billedPaise: billed = 0, collectedPaise: paid = 0, duePaise: due = 0, overduePaise: overdue = 0 } = summary.data ?? {};
  const pending = due - overdue;
  const months = (summary.data?.months ?? []).map((m) => m.slice(0, 7));
  const error = bills.error || summary.error;
  const shown = bills.data?.items ?? [];

  return (
    <div className="space-y-5">
      <PageHeader
        eyebrow="Billing · Admin"
        title="Bill management"
        subtitle="Every bill for the society. Void, waive, or write off. Apartment code is the primary key for every bill."
        actions={write ? (
          <Link to="/admin/billing/generate" className="inline-flex items-center gap-2 h-11 px-4 rounded-[var(--radius-button)] bg-[var(--color-forest)] text-white text-sm font-semibold hover:bg-[var(--color-ink)]">
            <FilePlus2 size={17} /> Generate bills
          </Link>
        ) : undefined}
      />
      {error && <Alert>{error}</Alert>}
      {notice && <Alert kind="success">{notice}</Alert>}
      <ReasonDialog
        open={!!action}
        title={action ? `${ACTIONS[action.kind].title} ${action.bill.aptCode}` : ''}
        confirmText={action ? ACTIONS[action.kind].button : ''}
        danger={!!action && ACTIONS[action.kind].danger}
        onClose={() => setAction(null)}
        onConfirm={async (reason) => {
          const { kind, bill } = action!;
          const url = `/admin/accounting/bills/${bill.id}/${ACTIONS[kind].path}`;
          if (kind === 'writeOff') {
            const amountPaise = toPaise(amount);
            if (!amountPaise || amountPaise > outstandingPaise(bill)) {
              throw new Error(`Enter an amount up to ${rupees(outstandingPaise(bill))}.`);
            }
            await orThrowMessage(api.post(url, { amountPaise, reason }));
          } else if (kind === 'reverse') {
            await orThrowMessage(api.post(url, { reason }));
          } else {
            await orThrowMessage(api.post(url, null, { params: { reason } }));
          }
          setNotice(ACTIONS[kind].done);
          await Promise.all([bills.reload(), summary.reload(), writeOffs.reload()]);
        }}
      >
        {action?.kind === 'writeOff' && (
          <>
            <p className="text-sm text-[var(--color-neutral-600)]">
              The flat no longer owes this amount, and it counts as an expense of the society. Residents see the amount, not the reason.
            </p>
            <Field label="Amount (₹)" hint={`The bill still owes ${rupees(outstandingPaise(action.bill))}`}>
              <input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
            </Field>
          </>
        )}
      </ReasonDialog>

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <StatTile i={1} label="Total billed" value={<CountUp value={billed} format={(n) => compactRupees(n)} />} />
        <StatTile i={2} label="Collected" tone="green" value={<CountUp value={paid} format={(n) => compactRupees(n)} />} progress={billed ? paid / billed : 0} />
        <StatTile i={3} label="Pending" tone="amber" value={<CountUp value={pending} format={(n) => compactRupees(n)} />} />
        <StatTile i={4} label="Overdue" tone="red" value={<CountUp value={overdue} format={(n) => compactRupees(n)} />} />
      </div>

      <div className="flex flex-col sm:flex-row gap-3">
        <SearchField className="flex-1" placeholder="Search apt code" value={query} onChange={(e) => first(setQuery)(e.target.value)} aria-label="Search apartment code" />
        <select className={`${inputCls} sm:w-48 h-12`} value={month} onChange={(e) => first(setMonth)(e.target.value)} aria-label="Month">
          <option value="">All months</option>
          {months.map((m) => <option key={m} value={m}>{new Date(`${m}-01`).toLocaleDateString('en-IN', { month: 'short', year: 'numeric' })}</option>)}
        </select>
      </div>
      <Chips value={filter} onChange={first(setFilter)} options={FILTERS} />

      <Surface padded={false} i={5}>
        {bills.loading && !bills.data ? (
          <Empty>Loading bills...</Empty>
        ) : shown.length === 0 ? (
          <Empty>{summary.data?.months.length === 0 ? 'No bills found.' : 'No bills match.'}</Empty>
        ) : (
          <div className="px-4">
            <Table head={<><Th>Apt code</Th><Th>Period</Th><Th right>Total</Th><Th right>Paid</Th><Th>Status</Th>{write && <Th />}</>}>
              {shown.map((bill) => (
                  <tr key={bill.id} className="hover:bg-[var(--color-page)]/60">
                    <Td><AptTag code={bill.aptCode} /></Td>
                    <Td className="text-[var(--color-text-muted)] whitespace-nowrap">{new Date(bill.billingMonth).toLocaleDateString('en-IN', { year: 'numeric', month: 'short' })}{bill.billType === 'SPECIAL_CHARGE' ? ' · special' : ''}</Td>
                    <Td right className="tnum font-semibold">{wholeRupees(bill.totalPaise)}</Td>
                    <Td right className="tnum text-[var(--color-text-muted)]">{wholeRupees(bill.amountPaidPaise)}</Td>
                    <td className="py-3.5 pr-3">
                      <StatusPill status={shownStatus(bill)} />
                      {(bill.writtenOffPaise ?? 0) > 0 && (
                        <div className="mt-1 text-xs text-[var(--color-text-muted)]">
                          <p>Written off {rupees(bill.writtenOffPaise)}</p>
                          {(writeOffs.data ?? []).filter((w) => w.billId === bill.id && !w.reversedAt).map((w) => (
                            <p key={w.id}>{rupees(w.amountPaise)} by {w.writtenOffBy}: {w.reason}</p>
                          ))}
                        </div>
                      )}
                    </td>
                    {write && (
                      <td className="py-3.5 text-right whitespace-nowrap space-x-2">
                        {writeOff && isPayable(bill) && (
                          <Button size="sm" variant="secondary" onClick={() => {
                            setAmount(paiseToInput(outstandingPaise(bill)));
                            setAction({ kind: 'writeOff', bill });
                          }}>Write off</Button>
                        )}
                        {writeOff && (bill.writtenOffPaise ?? 0) > 0 && (
                          <Button size="sm" variant="secondary" onClick={() => setAction({ kind: 'reverse', bill })}>Undo write-off</Button>
                        )}
                        {(bill.lateFeePaise ?? 0) > 0 && bill.status !== 'VOID' && !bill.writtenOffPaise && (
                          <Button size="sm" variant="secondary" onClick={() => setAction({ kind: 'waive', bill })}>Waive late fee</Button>
                        )}
                        {bill.status !== 'VOID' && bill.status !== 'PAID' && !bill.writtenOffPaise && (
                          <Button size="sm" variant="danger" onClick={() => setAction({ kind: 'void', bill })}>Void</Button>
                        )}
                      </td>
                    )}
                  </tr>
              ))}
            </Table>
            <div className="pb-4"><Pager page={bills.data} busy={bills.loading} onPage={setPage} /></div>
          </div>
        )}
      </Surface>
      <FootNote>Apartment code is the primary key for every bill. Residents see amounts, not the reasons you enter.</FootNote>
    </div>
  );
};
