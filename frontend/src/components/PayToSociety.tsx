import React, { useState } from 'react';
import { Button } from './ui/Button';
import { CopyButton } from './ui/CopyButton';
import { Alert, Field } from './ui/Kit';
import { inputCls } from './ui/styles';
import { dues, rupees, type Bill, type SocietyPaymentDetails } from '../services/dues';
import { apiMessage } from '../services/errors';
import {
  checkUtrForm, earliestPaymentDate, paiseToInput, PAYMENT_METHODS, todayInIndia, type UtrForm, type UtrFormErrors,
} from '../services/utrPayment';

const Detail: React.FC<{ label: string; value?: string | null; copy?: boolean }> = ({ label, value, copy }) =>
  value ? (
    <div className="flex items-center justify-between gap-3 py-2 border-b border-[var(--color-neutral-100)] text-sm">
      <span className="text-[var(--color-neutral-600)]">{label}</span>
      <span className="flex items-center gap-2 min-w-0">
        <span className="font-medium text-[var(--color-neutral-900)] break-all text-right">{value}</span>
        {copy && <CopyButton value={value} label={label} />}
      </span>
    </div>
  ) : null;

const isPhone = () => /Android|iPhone|iPod/i.test(navigator.userAgent);

/**
 * W1: pay the society's own UPI ID or bank account, then submit the UTR. The bill changes only
 * when the committee confirms the payment, so a submission never shows the bill as paid.
 */
export const PayToSociety: React.FC<{ bill: Bill; details: SocietyPaymentDetails; onSubmitted: () => Promise<void> }> = ({
  bill, details, onSubmitted,
}) => {
  const payablePaise = details.payablePaise ?? 0;
  const [form, setForm] = useState<UtrForm>({
    amount: paiseToInput(payablePaise), method: 'UPI', utr: '', paymentDate: todayInIndia(), note: '',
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

  const set = (key: keyof UtrForm) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) =>
    setForm((f) => ({ ...f, [key]: e.target.value }));

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const checked = checkUtrForm(form, { id: bill.id, billingMonth: bill.billingMonth, payablePaise });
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

  const field = (key: keyof UtrForm, label: string, control: React.ReactNode, hint?: string) => (
    <div>
      <Field label={label} hint={hint}>{control}</Field>
      {errors[key] && <p className="text-xs text-[var(--color-danger)] mt-1" role="alert">{errors[key]}</p>}
    </div>
  );

  return (
    <section className="space-y-5" aria-label="Pay to society">
      <div>
        <h3 className="text-base font-semibold text-[var(--color-neutral-900)]">Pay to society</h3>
        <p className="text-sm text-[var(--color-neutral-600)] mt-1">
          Pay {rupees(payablePaise)} to your society from any UPI or bank app, then enter the UTR below.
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

      {details.upiLink && isPhone() && (
        <a
          href={details.upiLink}
          className="flex items-center justify-center h-12 rounded-[var(--radius-button)] border border-[var(--color-border)] font-semibold text-[var(--color-forest)] hover:bg-[var(--color-action-soft)]"
        >
          Open UPI app
        </a>
      )}

      <form onSubmit={submit} className="space-y-4 border-t border-[var(--color-border)] pt-5" noValidate>
        <h4 className="text-sm font-semibold text-[var(--color-neutral-900)]">Already paid? Enter the details</h4>
        {error && <Alert>{error}</Alert>}
        <div className="grid gap-4 sm:grid-cols-2">
          {field('amount', 'Amount (₹)', <input className={inputCls} inputMode="decimal" value={form.amount} onChange={set('amount')} />)}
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
          <input className={inputCls} type="date" value={form.paymentDate} min={earliestPaymentDate(bill.billingMonth)} max={todayInIndia()} onChange={set('paymentDate')} />)}
        {field('note', 'Note (optional)', <textarea className={inputCls} rows={2} value={form.note} onChange={set('note')} />)}
        <Button type="submit" className="w-full" isLoading={busy}>Submit payment</Button>
      </form>
    </section>
  );
};
