import React, { useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { useSearchParams } from 'react-router-dom';
import { ConfirmedBy, EnteredBy } from '../../components/PaymentActors';
import { PaymentReview } from '../../components/PaymentReview';
import { ToConfirm, type SubmittedPayment } from '../../components/ToConfirm';
import { type ConfirmPreview, confirmBody, needsReview } from '../../services/confirmPreview';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Pager, Panel, Pill, ReasonDialog, Table, Tabs, Td, Th } from '../../components/ui/Kit';
import { inputCls } from '../../components/ui/styles';
import { useAuth } from '../../contexts/AuthContext';
import { FlatsNotice } from '../../components/FlatsNotice';
import { useFlatOptions } from '../../hooks/useFlatOptions';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import type { components } from '../../api/types';
import { rupees } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { toPaise } from '../../services/money';
import type { Page } from '../../services/paging';
import { canSeeCredit, canWriteAccounts } from '../../services/permissions';

/** W2: payments to confirm. FT2 and FT6 parity: flagged payments, credit and refunds, manual journal, special charges, waivers. */

const base = '/admin/accounting';

type AdminPayment = components['schemas']['AdminPaymentDto'];

type Tab = 'submitted' | 'flagged' | 'all' | 'credit' | 'journal' | 'special' | 'waivers';

// A flat's dues and credit are not here: they change with its bills, so the server refuses them in a journal.
const JOURNAL_ACCOUNTS = ['BANK', 'MAINTENANCE_INCOME', 'LATE_FEE', 'SPECIAL_CHARGE', 'EXPENSE', 'MANUAL'] as const;
const label = (k: string) => k.replace(/_/g, ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase());

const Flagged: React.FC<{ write: boolean }> = ({ write }) => {
  const list = useLoad(async () => (await api.get<AdminPayment[]>(`${base}/payments/flagged`)).data);
  const [busy, setBusy] = useState('');
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [rejecting, setRejecting] = useState<string | null>(null);
  const [review, setReview] = useState<{ id: string; preview: ConfirmPreview } | null>(null);

  const confirm = async (id: string, shown?: ConfirmPreview) => {
    setBusy(id);
    setMsg(null);
    try {
      const preview = shown ?? (await api.get<ConfirmPreview>(`${base}/payments/${id}/confirm-preview`)).data;
      if (!shown && needsReview(preview)) return setReview({ id, preview });
      await api.post(`${base}/payments/${id}/confirm`, confirmBody(preview));
      setMsg({ kind: 'success', text: 'Payment confirmed and applied to the bill.' });
      await list.reload();
    } catch (e) {
      setMsg({ kind: 'error', text: apiMessage(e, 'Could not confirm the payment.') });
    } finally {
      setBusy('');
    }
  };

  if (list.loading) return <Loading />;
  if (list.error) return <Alert>{list.error}</Alert>;
  return (
    <>
      <p className="text-sm text-[var(--color-neutral-600)]">
        Payments the server could not match safely (amount or bill mismatch). Confirm applies one like an offline payment; reject marks it failed.
      </p>
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {!list.data?.length ? <Empty>No flagged payments.</Empty> : (
        <Table head={<><Th>Date</Th><Th>Flat</Th><Th right>Amount</Th><Th>Method</Th><Th>Reference</Th><Th>Entered by</Th><Th>Confirmed by</Th><Th>Note</Th>{write && <Th />}</>}>
          {list.data.map((p) => (
            <tr key={p.id}>
              <Td>{p.paymentDate ? new Date(p.paymentDate).toLocaleDateString('en-IN') : '-'}</Td>
              <Td>{p.aptCode ?? '-'}</Td>
              <Td right>{rupees(p.amountPaise)}</Td>
              <Td>{p.paymentMethod ?? '-'}</Td>
              <Td mono>{p.referenceId ?? '-'}</Td>
              <Td><EnteredBy payment={p} /></Td>
              <Td><ConfirmedBy payment={p} /></Td>
              <Td>{p.notes ?? ''}</Td>
              {write && (
                <Td right>
                  <div className="flex gap-2 justify-end">
                    <Button size="sm" isLoading={busy === p.id} onClick={() => confirm(p.id!)}>Confirm</Button>
                    <Button size="sm" variant="danger" disabled={!!busy} onClick={() => setRejecting(p.id!)}>Reject</Button>
                  </div>
                </Td>
              )}
            </tr>
          ))}
        </Table>
      )}
      <PaymentReview
        preview={review?.preview ?? null}
        title="Confirm flagged payment"
        verb="Confirming"
        action="Confirm"
        onClose={() => setReview(null)}
        onConfirm={(preview) => confirm(review!.id, preview)}
      />
      <ReasonDialog
        open={!!rejecting}
        title="Reject flagged payment"
        label="Note"
        confirmText="Reject payment"
        danger
        onClose={() => setRejecting(null)}
        onConfirm={async (note) => {
          await orThrowMessage(api.post(`${base}/payments/${rejecting}/reject`, { note }));
          setMsg({ kind: 'success', text: 'Payment rejected.' });
          await list.reload();
        }}
      />
    </>
  );
};

/** V3: every payment, read only, with who entered it and who confirmed or rejected it. */
const AllPayments: React.FC = () => {
  const [page, setPage] = useState(0);
  const list = useLoad(async () => (await api.get<Page<AdminPayment>>(`${base}/payments/page`, { params: { page } })).data, [page]);
  if (list.loading && !list.data) return <Loading />;
  if (list.error) return <Alert>{list.error}</Alert>;
  return !list.data?.items.length ? <Empty>No payments yet.</Empty> : (
    <>
    <Table head={<><Th>Date</Th><Th>Flat</Th><Th right>Amount</Th><Th>Method</Th><Th>Reference</Th><Th>Status</Th><Th>Entered by</Th><Th>Confirmed by</Th></>}>
      {list.data.items.map((p) => (
        <tr key={p.id}>
          <Td>{p.paymentDate ? new Date(p.paymentDate).toLocaleDateString('en-IN') : '-'}</Td>
          <Td>{p.aptCode ?? '-'}</Td>
          <Td right>{rupees(p.amountPaise)}</Td>
          <Td>{p.paymentMethod ? label(p.paymentMethod) : '-'}</Td>
          <Td mono>{p.referenceId ?? '-'}</Td>
          <Td>{p.status === 'FAILED' ? 'Rejected' : label(p.status ?? '-')}</Td>
          <Td><EnteredBy payment={p} /></Td>
          <Td><ConfirmedBy payment={p} /></Td>
        </tr>
      ))}
    </Table>
    <Pager page={list.data} busy={list.loading} onPage={setPage} />
    </>
  );
};

const Credit: React.FC<{ write: boolean }> = ({ write }) => {
  const list = useLoad(async () => (await api.get<{ flatId: string; aptCode: string; balancePaise: number }[]>(`${base}/advances`)).data);
  const [refund, setRefund] = useState<{ flatId: string; aptCode: string; balancePaise: number } | null>(null);
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [done, setDone] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!refund) return;
    const paise = toPaise(amount);
    if (!paise) return setError('Enter an amount in rupees, like 500 or 500.50.');
    if (paise > refund.balancePaise) return setError(`The flat only has ${rupees(refund.balancePaise)} of credit.`);
    if (!note.trim()) return setError('A note is required (how the money was returned).');
    setBusy(true);
    setError('');
    try {
      await api.post(`${base}/advances/refund`, { flatId: refund.flatId, amountPaise: paise, note: note.trim() });
      setDone(`Refunded ${rupees(paise)} to ${refund.aptCode}.`);
      setRefund(null);
      setAmount('');
      setNote('');
      await list.reload();
    } catch (err) {
      setError(apiMessage(err, 'Could not record the refund.'));
    } finally {
      setBusy(false);
    }
  };

  if (list.loading) return <Loading />;
  if (list.error) return <Alert>{list.error}</Alert>;
  const flats = (list.data ?? []).filter((f) => f.balancePaise > 0);
  return (
    <>
      <p className="text-sm text-[var(--color-neutral-600)]">Money flats paid ahead. It is used up by their next bills, or refunded here.</p>
      {done && <Alert kind="success">{done}</Alert>}
      {!flats.length ? <Empty>No flat has credit.</Empty> : (
        <Table head={<><Th>Flat</Th><Th right>Credit</Th>{write && <Th />}</>}>
          {flats.map((f) => (
            <tr key={f.flatId}>
              <Td>{f.aptCode}</Td>
              <Td right>{rupees(f.balancePaise)}</Td>
              {write && <Td right><Button size="sm" variant="secondary" onClick={() => { setRefund(f); setError(''); setDone(''); }}>Refund</Button></Td>}
            </tr>
          ))}
        </Table>
      )}
      {refund && (
        <form onSubmit={submit} className="space-y-3 border-t pt-4 max-w-md">
          <h3 className="font-semibold">Refund credit to {refund.aptCode}</h3>
          {error && <Alert>{error}</Alert>}
          <Field label="Amount (₹)" hint={`Up to ${rupees(refund.balancePaise)}`}>
            <input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
          </Field>
          <Field label="Note"><input className={inputCls} value={note} onChange={(e) => setNote(e.target.value)} placeholder="e.g. UPI refund, ref 1234" /></Field>
          <div className="flex gap-2">
            <Button type="submit" isLoading={busy}>Record refund</Button>
            <Button type="button" variant="ghost" onClick={() => setRefund(null)}>Cancel</Button>
          </div>
        </form>
      )}
    </>
  );
};

const Journal: React.FC<{ write: boolean }> = ({ write }) => {
  const list = useLoad(async () =>
    (await api.get<{ id: string; entryDate: string; debitAccount: string; creditAccount: string; debitAmountPaise: number; description: string }[]>(`${base}/journal`)).data,
  );
  const [debit, setDebit] = useState<string>('EXPENSE');
  const [credit, setCredit] = useState<string>('BANK');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [error, setError] = useState('');
  const [done, setDone] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const paise = toPaise(amount);
    if (debit === credit) return setError('Debit and credit must be different accounts.');
    if (!paise) return setError('Enter an amount in rupees, like 1200 or 1200.50.');
    if (!description.trim()) return setError('A description is required.');
    setBusy(true);
    setError('');
    setDone('');
    try {
      await api.post(`${base}/journal`, {
        debitAccountType: debit,
        creditAccountType: credit,
        amountPaise: paise,
        description: description.trim(),
      });
      setDone(`Posted ${rupees(paise)}: ${label(debit)} / ${label(credit)}.`);
      setAmount('');
      setDescription('');
      await list.reload();
    } catch (err) {
      setError(apiMessage(err, 'Could not post the entry.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      {write && (
        <form onSubmit={submit} className="space-y-3 max-w-2xl">
          <p className="text-sm text-[var(--color-neutral-600)]">Journal entries are permanent. To undo one, post the opposite entry. To change what a flat
            owes, use its bill: write it off, void it, waive the late fee or add a special charge.</p>
          {error && <Alert>{error}</Alert>}
          {done && <Alert kind="success">{done}</Alert>}
          <div className="grid gap-3 sm:grid-cols-3">
            <Field label="Debit">
              <select className={inputCls} value={debit} onChange={(e) => setDebit(e.target.value)}>
                {JOURNAL_ACCOUNTS.map((a) => <option key={a} value={a}>{label(a)}</option>)}
              </select>
            </Field>
            <Field label="Credit">
              <select className={inputCls} value={credit} onChange={(e) => setCredit(e.target.value)}>
                {JOURNAL_ACCOUNTS.map((a) => <option key={a} value={a}>{label(a)}</option>)}
              </select>
            </Field>
            <Field label="Amount (₹)"><input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} /></Field>
          </div>
          <Field label="Description"><input className={inputCls} value={description} onChange={(e) => setDescription(e.target.value)} /></Field>
          <Button type="submit" isLoading={busy}>Post entry</Button>
        </form>
      )}
      <h3 className="font-semibold pt-2">Manual entries</h3>
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No manual entries yet.</Empty> : (
        <Table head={<><Th>Date</Th><Th>Debit</Th><Th>Credit</Th><Th right>Amount</Th><Th>Description</Th></>}>
          {list.data.map((j) => (
            <tr key={j.id}>
              <Td>{new Date(j.entryDate).toLocaleDateString('en-IN')}</Td><Td>{label(j.debitAccount)}</Td><Td>{label(j.creditAccount)}</Td>
              <Td right>{rupees(j.debitAmountPaise)}</Td><Td>{j.description}</Td>
            </tr>
          ))}
        </Table>
      )}
    </>
  );
};

const SpecialCharge: React.FC = () => {
  const options = useFlatOptions();
  const { flats } = options;
  const [flatId, setFlatId] = useState('');
  const [title, setTitle] = useState('');
  const [amount, setAmount] = useState('');
  const [dueDate, setDueDate] = useState('');
  const [error, setError] = useState('');
  const [done, setDone] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const paise = toPaise(amount);
    if (!flatId) return setError('Choose a flat.');
    if (!title.trim()) return setError('A title is required, e.g. "Water tanker, March".');
    if (!paise) return setError('Enter an amount in rupees.');
    if (!dueDate) return setError('Choose a due date.');
    setBusy(true);
    setError('');
    setDone('');
    try {
      await api.post(`${base}/bills/special`, { flatId, title: title.trim(), amountPaise: paise, dueDate });
      setDone(`Special charge of ${rupees(paise)} billed to ${flats.find((f) => f.id === flatId)?.code ?? 'the flat'}.`);
      setTitle('');
      setAmount('');
    } catch (err) {
      setError(apiMessage(err, 'Could not create the charge.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-3 max-w-2xl">
      <p className="text-sm text-[var(--color-neutral-600)]">A one-off bill for one flat, outside the monthly maintenance. The resident pays it like any bill.</p>
      <FlatsNotice options={options} />
      {error && <Alert>{error}</Alert>}
      {done && <Alert kind="success">{done}</Alert>}
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Flat">
          <select className={inputCls} value={flatId} onChange={(e) => setFlatId(e.target.value)}>
            <option value="">Choose a flat</option>
            {flats.map((f) => <option key={f.id} value={f.id}>{f.code}</option>)}
          </select>
        </Field>
        <Field label="Title"><input className={inputCls} value={title} onChange={(e) => setTitle(e.target.value)} /></Field>
        <Field label="Amount (₹)"><input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} /></Field>
        <Field label="Due date"><input type="date" className={inputCls} value={dueDate} onChange={(e) => setDueDate(e.target.value)} /></Field>
      </div>
      <Button type="submit" isLoading={busy}>Create charge</Button>
    </form>
  );
};

const Waivers: React.FC = () => {
  const list = useLoad(async () =>
    (await api.get<{ id: string; waivedAmountPaise: number; reason: string; aptCode?: string; createdAt: string }[]>(`${base}/late-fee-waivers`)).data,
  );
  if (list.loading) return <Loading />;
  if (list.error) return <Alert>{list.error}</Alert>;
  return !list.data?.length ? <Empty>No late fees have been waived.</Empty> : (
    <Table head={<><Th>Date</Th><Th>Flat</Th><Th right>Waived</Th><Th>Reason</Th></>}>
      {list.data.map((w) => (
        <tr key={w.id}><Td>{new Date(w.createdAt).toLocaleDateString('en-IN')}</Td><Td>{w.aptCode ?? '-'}</Td><Td right>{rupees(w.waivedAmountPaise)}</Td><Td>{w.reason}</Td></tr>
      ))}
    </Table>
  );
};

export const MoneyDesk: React.FC = () => {
  const { role } = useAuth();
  const write = canWriteAccounts(role);
  const [params] = useSearchParams();
  const submitted = useLoad(async () => (await api.get<SubmittedPayment[]>(`${base}/payments/submitted`)).data);
  const count = submitted.data?.length ?? 0;
  const tabs: [Tab, string][] = [['submitted', count ? `To confirm (${count})` : 'To confirm'], ['flagged', 'Flagged payments'], ['all', 'All payments']];
  if (canSeeCredit(role)) tabs.push(['credit', 'Credit & refunds']);
  tabs.push(['journal', 'Manual journal']);
  if (write) tabs.push(['special', 'Special charge']);
  tabs.push(['waivers', 'Late-fee waivers']);
  const [chosen, setTab] = useState<Tab | null>(params.get('tab') === 'to-confirm' ? 'submitted' : params.get('tab') === 'flagged' ? 'flagged' : null);
  // Until someone picks a tab: To confirm, unless the list loaded and there is nothing in it.
  const tab = chosen ?? (submitted.data && !count ? 'flagged' : 'submitted');

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Accounts · Admin" title="Payments & adjustments" subtitle="Confirm UTRs, check flagged payments, credits, journals and late-fee waivers." actions={!write && <Pill tone="blue">Read only</Pill>} />
    <Panel title="Payments">
      <Tabs value={tab} onChange={setTab} tabs={tabs} />
      {tab === 'submitted' && <ToConfirm list={submitted} write={write} onAction={() => setTab('submitted')} />}
      {tab === 'flagged' && <Flagged write={write} />}
      {tab === 'all' && <AllPayments />}
      {tab === 'credit' && <Credit write={write} />}
      {tab === 'journal' && <Journal write={write} />}
      {tab === 'special' && write && <SpecialCharge />}
      {tab === 'waivers' && <Waivers />}
    </Panel>
    </div>
  );
};
