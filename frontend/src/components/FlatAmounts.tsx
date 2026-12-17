import React, { useState } from 'react';
import { orThrowMessage, useLoad } from '../hooks/useLoad';
import api from '../services/api';
import { addMonths, amountNow, currentMonth, type FlatAmountChange } from '../services/billingMonths';
import { monthLabel, rupees } from '../services/dues';
import { toPaise } from '../services/money';
import { Button } from './ui/Button';
import { Alert, Field, Loading, Table, Td, Th } from './ui/Kit';
import { Modal } from './ui/Modal';
import { inputCls } from './ui/styles';

/** W5: a flat's own monthly amount: what applies now, every change, and upcoming changes that can be cancelled. */
export const FlatAmounts: React.FC<{ flat: { id: string; code: string }; onClose: () => void }> = ({ flat, onClose }) => {
  const base = `/admin/flats/${flat.id}/billing`;
  const schedule = useLoad(async () => (await api.get<FlatAmountChange[]>(`${base}/schedule`)).data);
  const [amount, setAmount] = useState('');
  const [month, setMonth] = useState(currentMonth());
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const rows = schedule.data ?? [];
  const now = amountNow(rows);

  const run = async (request: () => Promise<unknown>) => {
    setBusy(true);
    setError('');
    try {
      await orThrowMessage(request());
      setAmount('');
      await schedule.reload();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  };
  const save = (e: React.FormEvent) => {
    e.preventDefault();
    const customAmountPaise = toPaise(amount);
    if (!customAmountPaise) return setError('Enter an amount in rupees, like 3200 or 3200.50.');
    void run(() => api.put(base, { customAmountPaise, effectiveFrom: `${month}-01` }));
  };

  return (
    <Modal isOpen onClose={onClose} title={`Monthly amount for ${flat.code}`}>
      <div className="space-y-4">
        {error && <Alert>{error}</Alert>}
        {schedule.loading ? <Loading /> : schedule.error ? <Alert>{schedule.error}</Alert> : (
          <>
            <p className="text-sm">
              {now === null ? "This month the society's amount applies." : `This month the flat pays its own amount, ${rupees(now)}.`}
            </p>
            {rows.length > 0 && (
              <Table head={<><Th>From</Th><Th right>Amount</Th><Th /></>}>
                {rows.map((row) => (
                  <tr key={row.effectiveFrom}>
                    <Td>{monthLabel(row.effectiveFrom!)}</Td>
                    <Td right>{row.customAmountPaise == null ? "Society's amount" : rupees(row.customAmountPaise)}</Td>
                    <Td right>
                      {row.upcoming && (
                        <Button size="sm" variant="ghost" disabled={busy} onClick={() => run(() => api.delete(`${base}/schedule/${row.effectiveFrom}`))}>
                          Cancel change
                        </Button>
                      )}
                    </Td>
                  </tr>
                ))}
              </Table>
            )}
            <form onSubmit={save} className="space-y-3">
              <div className="grid gap-3 sm:grid-cols-2">
                <Field label="New amount (₹)"><input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} /></Field>
                <Field label="Starting from">
                  <input type="month" required className={inputCls} min={addMonths(currentMonth(), -2)} value={month} onChange={(e) => setMonth(e.target.value)} />
                </Field>
              </div>
              <p className="text-xs text-[var(--color-neutral-600)]">Bills already made do not change. Earlier months keep their amount.</p>
              <div className="flex justify-end gap-2">
                {rows.length > 0 && month && (
                  <Button type="button" variant="secondary" disabled={busy} onClick={() => run(() => api.delete(base, { params: { from: `${month}-01` } }))}>
                    Use society&apos;s amount from {monthLabel(`${month}-01`)}
                  </Button>
                )}
                <Button type="submit" isLoading={busy}>Save amount</Button>
              </div>
            </form>
          </>
        )}
      </div>
    </Modal>
  );
};
