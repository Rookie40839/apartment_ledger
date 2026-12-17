import React, { useState } from 'react';
import { dues, monthLabel, rupees, type SocietyPaymentDetails } from '../services/dues';
import { apiMessage } from '../services/errors';
import { MAX_BILLS, type BillToPay } from '../services/utrPayment';
import { PayToSociety } from './PayToSociety';
import { Button } from './ui/Button';
import { Alert } from './ui/Kit';

/** V2: tick the unpaid bills one transfer covered, then enter its UTR once. */
export const PaySeveralBills: React.FC<{ bills: BillToPay[]; onSubmitted: () => Promise<void>; onCancel: () => void }> = ({
  bills, onSubmitted, onCancel,
}) => {
  const [chosen, setChosen] = useState<ReadonlySet<string>>(new Set());
  const [details, setDetails] = useState<SocietyPaymentDetails | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const selected = bills.filter((b) => chosen.has(b.id));
  const total = selected.reduce((sum, b) => sum + b.payablePaise, 0);

  const toggle = (id: string) =>
    setChosen((was) => {
      const now = new Set(was);
      if (!now.delete(id)) now.add(id);
      return now;
    });

  const next = async () => {
    setBusy(true);
    setError('');
    try {
      setDetails(await dues.paymentDetails(selected[0].id));
    } catch (e) {
      setError(apiMessage(e, 'Could not load the payment details.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="border border-[var(--color-border)] rounded-xl p-5 space-y-4" aria-label="Pay several bills">
      {error && <Alert>{error}</Alert>}
      {details ? (
        <>
          <PayToSociety bills={selected} details={details} onSubmitted={onSubmitted} />
          <Button variant="secondary" onClick={() => setDetails(null)}>Change bills</Button>
        </>
      ) : (
        <>
          <p className="text-sm text-[var(--color-neutral-600)]">Tick the bills you are paying with one transfer.</p>
          <ul className="divide-y divide-[var(--color-neutral-100)]">
            {bills.map((b) => (
              <li key={b.id}>
                <label className="flex items-center gap-3 py-3 text-sm cursor-pointer">
                  <input
                    type="checkbox"
                    className="w-4 h-4"
                    checked={chosen.has(b.id)}
                    disabled={!chosen.has(b.id) && chosen.size >= MAX_BILLS}
                    onChange={() => toggle(b.id)}
                  />
                  <span className="flex-1 font-medium">{monthLabel(b.billingMonth)}</span>
                  <span>{rupees(b.payablePaise)}</span>
                </label>
              </li>
            ))}
          </ul>
          <div className="flex gap-3">
            <Button isLoading={busy} disabled={selected.length === 0} onClick={next}>
              {selected.length ? `Pay ${rupees(total)}` : 'Choose bills'}
            </Button>
            <Button variant="secondary" onClick={onCancel}>Cancel</Button>
          </div>
        </>
      )}
    </section>
  );
};
