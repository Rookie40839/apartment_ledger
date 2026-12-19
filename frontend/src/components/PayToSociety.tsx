import React, { useState } from 'react';
import { Button } from './ui/Button';
import { CopyButton } from './ui/CopyButton';
import { Alert, Field } from './ui/Kit';
import { inputCls } from './ui/styles';
import { dues, monthLabel, rupees, type SocietyPaymentDetails } from '../services/dues';
import { apiMessage } from '../services/errors';
import {
  checkUtrForm, earliestDateFor, paiseToInput, PAYMENT_METHODS, todayInIndia, type BillToPay, type UtrForm, type UtrFormErrors,
} from '../services/utrPayment';

const Detail: React.FC<{ label: string; value?: string | null; copy?: boolean }> = ({ label, value, copy }) =>
  value ? (
    <div className="flex items-center justify-between gap-3 py-2 text-[14px]">
      <span className="text-[var(--color-text-muted)] shrink-0">{label}</span>
      <span className="flex items-center gap-2 min-w-0">
        <span className="font-medium text-[var(--color-text)] break-all text-right">{value}</span>
        {copy && <CopyButton value={value} label={label} />}
      </span>
    </div>
  ) : null;

const isPhone = () => /Android|iPhone|iPod/i.test(navigator.userAgent);

/**
 * W1: pay the society's own UPI ID or bank account, then submit the UTR. The bill changes only
 * when the committee confirms the payment, so a submission never shows the bill as paid.
 * V2: one transfer, so one UTR, may pay several bills.
 */
export const PayToSociety: React.FC<{ bills: BillToPay[]; details: SocietyPaymentDetails; onSubmitted: () => Promise<void> }> = ({
  bills, details, onSubmitted,
}) => {
  const several = bills.length > 1;
  const payablePaise = bills.reduce((sum, b) => sum + b.payablePaise, 0);
  const [form, setForm] = useState<UtrForm>({
    amounts: Object.fromEntries(bills.map((b) => [b.id, paiseToInput(b.payablePaise)])), method: 'UPI', utr: '', paymentDate: todayInIndia(), note: '',
  });
  const [errors, setErrors] = useState<UtrFormErrors>({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  if (!details.configured) {
    return (
      <Alert kind="info">
        Your society has not added payment details yet. Pay as your committee tells you, then ask them to record it.
      </Alert>
    );
  }

  type Key = Exclude<keyof UtrForm, 'amounts'>;
  const set = (key: Key) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) =>
    setForm((f) => ({ ...f, [key]: e.target.value }));

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const checked = checkUtrForm(form, bills);
    setErrors(checked.errors);
    setError('');
    if (!checked.request) return;
    setBusy(true);
    try {
      await dues.submitPayment(checked.request);
    } catch (err) {
      setError(apiMessage(err, 'Could not submit the payment. Please try again.'));
      setBusy(false);
      return;
    }
    await onSubmitted();
  };

  const amountField = (b: BillToPay) => (
    <div key={b.id}>
      <Field label={several ? `${monthLabel(b.billingMonth)} (₹)` : 'Amount (₹)'}>
        <input
          className={inputCls}
          inputMode="decimal"
          value={form.amounts[b.id] ?? ''}
          onChange={(e) => setForm((f) => ({ ...f, amounts: { ...f.amounts, [b.id]: e.target.value } }))}
        />
      </Field>
      {errors.amounts?.[b.id] && <p className="text-xs text-[var(--color-danger)] mt-1" role="alert">{errors.amounts[b.id]}</p>}
    </div>
  );

  const field = (key: Key, label: string, control: React.ReactNode, hint?: string) => (
    <div>
      <Field label={label} hint={hint}>{control}</Field>
      {errors[key] && <p className="text-xs text-[var(--color-danger)] mt-1" role="alert">{errors[key]}</p>}
    </div>
  );

  return (
    <section className="space-y-5" aria-label="Pay to society">
      <div>
        <div className="flex items-center justify-between gap-3">
          <h3 className="eyebrow">Payment method</h3>
          <span className="h-6 px-2.5 rounded-full bg-[var(--color-action-soft)] text-[var(--color-forest)] text-xs font-medium grid place-items-center">UPI or bank transfer</span>
        </div>
        <p className="text-[14px] text-[var(--color-text)] mt-2">
          Pay {rupees(payablePaise)} to your society {several ? 'in one transfer ' : ''}from any UPI or bank app, then enter the UTR below.
        </p>
      </div>

      <div>
        <Detail label="Payee" value={details.payeeName} />
        <Detail label="UPI ID" value={details.upiVpa} copy />
        <Detail label="Account name" value={details.bankAccountName} />
        <Detail label="Account number" value={details.bankAccountNumber} copy />
        <Detail label="IFSC" value={details.ifsc} copy />
        <Detail label="Bank" value={details.bankName} />
      </div>

      {details.upiQrUrl && (
        <img src={details.upiQrUrl} alt="UPI QR code for your society" className="w-48 h-48 object-contain mx-auto border border-[var(--color-border)] rounded-lg" />
      )}

      {/* The link carries one bill's amount, so it would be wrong for several. */}
      {!several && details.upiLink && isPhone() && (
        <a
          href={details.upiLink}
          className="flex items-center justify-center h-12 rounded-[var(--radius-button)] border border-[var(--color-border)] font-semibold text-[var(--color-forest)] hover:bg-[var(--color-action-soft)]"
        >
          Open UPI app
        </a>
      )}

      <form onSubmit={submit} className="space-y-4 border-t border-[var(--color-border)] pt-5" noValidate>
        <h4 className="text-[15px] font-semibold text-[var(--color-text)]">Already paid? Enter the UTR</h4>
        {error && <Alert>{error}</Alert>}
        <div className="grid gap-4 sm:grid-cols-2">
          {bills.map(amountField)}
          {field('method', 'Paid by', (
            <select className={inputCls} value={form.method} onChange={set('method')}>
              {PAYMENT_METHODS.map(([key, text]) => <option key={key} value={key}>{text}</option>)}
            </select>
          ))}
        </div>
        {field('utr', 'UTR / reference number',
          <input className={inputCls} value={form.utr} onChange={set('utr')} autoComplete="off" maxLength={60} />,
          '12-digit UTR from your UPI app or bank SMS')}
        {field('paymentDate', 'Payment date',
          <input className={inputCls} type="date" value={form.paymentDate} min={earliestDateFor(bills)} max={todayInIndia()} onChange={set('paymentDate')} />)}
        {field('extra', 'Extra (kept as credit)',
          <input className={inputCls} inputMode="decimal" value={form.extra ?? ''} onChange={set('extra')} placeholder="0" />,
          'Only if you sent more than your bills. The committee confirms it.')}
        {field('note', 'Note (optional)', <textarea className={inputCls} rows={2} value={form.note} onChange={set('note')} />)}
        <Button type="submit" className="w-full" isLoading={busy}>I have paid: submit UTR</Button>
      </form>
    </section>
  );
};
