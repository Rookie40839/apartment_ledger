import React, { useState } from 'react';
import type { components } from '../api/types';
import type { useLoad } from '../hooks/useLoad';
import api from '../services/api';
import { monthLabel, rupees } from '../services/dues';
import { apiMessage, apiStatus } from '../services/errors';
import { Button } from './ui/Button';
import { CopyButton } from './ui/CopyButton';
import { Alert, Empty, Loading, ReasonDialog, Table, Td, Th } from './ui/Kit';

export type SubmittedPayment = components['schemas']['SubmittedPaymentDto'];

const base = '/admin/accounting/payments';
const MAX_NOTE = 500;

const day = (iso?: string | null) => (iso ? new Date(iso).toLocaleDateString('en-IN') : '-');
const moment = (iso?: string | null) => (iso ? new Date(iso).toLocaleString('en-IN', { dateStyle: 'short', timeStyle: 'short' }) : '-');

/** W2: payments residents submitted with a UTR. Nothing reaches the bill or ledger until one is confirmed here. */
export const ToConfirm: React.FC<{ list: ReturnType<typeof useLoad<SubmittedPayment[]>>; write: boolean; onAction: () => void }> = ({
  list, write, onAction,
}) => {
  const [busy, setBusy] = useState('');
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [rejecting, setRejecting] = useState<SubmittedPayment | null>(null);

  const confirm = async (p: SubmittedPayment) => {
    onAction();
    setBusy(p.id!);
    setMsg(null);
    try {
      await api.post(`${base}/${p.id}/confirm`);
      setMsg({ kind: 'success', text: `Confirmed ${rupees(p.amountPaise)} from ${p.aptCode}. ${(p.allocations?.length ?? 1) > 1 ? 'The bills are' : 'The bill is'} updated.` });
    } catch (e) {
      setMsg({ kind: 'error', text: apiMessage(e, 'Could not confirm the payment.') });
    }
    await list.reload(); // also after a failure: someone else may have handled it
    setBusy('');
  };

  const reject = async (p: SubmittedPayment, note: string) => {
    if (note.length > MAX_NOTE) throw new Error(`Keep the note to ${MAX_NOTE} characters.`);
    onAction();
    try {
      await api.post(`${base}/${p.id}/reject`, { note });
      setMsg({ kind: 'success', text: `Rejected the payment from ${p.aptCode}. The resident sees your note.` });
    } catch (e) {
      if (apiStatus(e) !== 409) throw new Error(apiMessage(e, 'Could not reject the payment.'), { cause: e });
      setMsg({ kind: 'error', text: apiMessage(e) }); // already handled: close the dialog and show the current list
    }
    await list.reload();
  };

  return (
    <>
      <p className="text-sm text-[var(--color-neutral-600)]">
        Find each UTR in your bank or UPI statement before confirming. Confirm applies the payment to every bill listed with it; reject leaves them unpaid.
      </p>
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {list.error ? <Alert>{list.error}</Alert> : !list.data ? <Loading /> : !list.data.length ? <Empty>Nothing to confirm.</Empty> : (
        <Table head={<><Th>Flat</Th><Th>Resident</Th><Th>Bills</Th><Th right>Amount</Th><Th>Method</Th><Th>UTR</Th><Th>Paid on</Th><Th>Submitted</Th><Th>Note</Th>{write && <Th />}</>}>
          {list.data.map((p) => (
            <tr key={p.id}>
              <Td>{p.aptCode ?? '-'}</Td>
              <Td>{p.residentName ?? '-'}</Td>
              <Td>
                <ul className="space-y-1">
                  {p.allocations?.map((a) => (
                    <li key={a.billId} className="whitespace-nowrap">
                      {a.billingMonth ? monthLabel(a.billingMonth) : '-'}
                      {p.allocations!.length > 1 && <span className="text-[var(--color-neutral-600)]"> · {rupees(a.amountPaise)}</span>}
                    </li>
                  ))}
                </ul>
              </Td>
              <Td right>{rupees(p.amountPaise)}</Td>
              <Td>{p.paymentMethod?.replace('_', ' ') ?? '-'}</Td>
              <Td>
                <span className="flex items-center gap-2">
                  <span className="font-mono text-xs">{p.utr ?? '-'}</span>
                  {p.utr && <CopyButton value={p.utr} label="UTR" />}
                </span>
              </Td>
              <Td>{day(p.paymentDate)}</Td>
              <Td>{moment(p.submittedAt)}</Td>
              <Td className="max-w-48 break-words">{p.notes ?? ''}</Td>
              {write && (
                <Td right>
                  <div className="flex gap-2 justify-end">
                    <Button size="sm" isLoading={busy === p.id} disabled={!!busy} onClick={() => confirm(p)}>Confirm</Button>
                    <Button size="sm" variant="danger" disabled={!!busy} onClick={() => setRejecting(p)}>Reject</Button>
                  </div>
                </Td>
              )}
            </tr>
          ))}
        </Table>
      )}
      <ReasonDialog
        open={!!rejecting}
        title={`Reject payment from ${rejecting?.aptCode ?? ''}`}
        label="Note for the resident"
        confirmText="Reject payment"
        danger
        onClose={() => setRejecting(null)}
        onConfirm={(note) => reject(rejecting!, note)}
      />
    </>
  );
};
