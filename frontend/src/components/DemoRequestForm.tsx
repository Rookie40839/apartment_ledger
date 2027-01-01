import React, { useEffect, useRef, useState } from 'react';
import api from '../services/api';
import { demoPayload, emptyDemoForm, validateDemo, type DemoErrors, type DemoForm } from '../services/demoRequest';
import { apiMessage } from '../services/errors';

const fields: { key: keyof DemoForm; label: string; type: string; autoComplete: string; inputMode?: 'numeric' | 'tel'; maxLength: number }[] = [
  { key: 'name', label: 'Your name', type: 'text', autoComplete: 'name', maxLength: 100 },
  { key: 'mobile', label: 'Mobile number', type: 'tel', autoComplete: 'tel', inputMode: 'tel', maxLength: 20 },
  { key: 'societyName', label: 'Society name', type: 'text', autoComplete: 'organization', maxLength: 150 },
  { key: 'city', label: 'City', type: 'text', autoComplete: 'address-level2', maxLength: 80 },
  { key: 'flats', label: 'Number of flats', type: 'text', autoComplete: 'off', inputMode: 'numeric', maxLength: 5 },
];

/** "Book a demo" on the landing page. Saved by the server and emailed to the platform team. */
export const DemoRequestForm: React.FC = () => {
  const [form, setForm] = useState(emptyDemoForm);
  const [errors, setErrors] = useState<DemoErrors>({});
  const [failed, setFailed] = useState('');
  const [state, setState] = useState<'editing' | 'sending' | 'sent'>('editing');
  const done = useRef<HTMLDivElement>(null);

  // The form is replaced by the thank-you, so move focus there or keyboard users are left nowhere.
  useEffect(() => {
    if (state === 'sent') done.current?.focus();
  }, [state]);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const found = validateDemo(form);
    setErrors(found);
    setFailed('');
    const first = fields.find((f) => found[f.key]);
    if (first) {
      document.getElementById(`demo-${first.key}`)?.focus();
      return;
    }
    setState('sending');
    try {
      await api.post('/demo-requests', demoPayload(form));
      setState('sent');
    } catch (err) {
      setFailed(apiMessage(err, 'Your request was not sent. Please try again.'));
      setState('editing');
    }
  };

  if (state === 'sent') {
    return (
      <div ref={done} tabIndex={-1} role="status" className="rounded-2xl bg-[var(--lw-lit)] p-7 text-[var(--color-ink)] outline-none">
        <p className="text-2xl font-bold tracking-tight">Thank you, {form.name.trim()}.</p>
        <p className="mt-2 text-[17px] leading-relaxed">We have your request for {form.societyName.trim()} and will call you on {form.mobile.trim()}.</p>
      </div>
    );
  }

  return (
    <form onSubmit={submit} noValidate>
      <div className="grid items-start gap-[18px] sm:grid-cols-2">
        {fields.map((f) => (
          <div key={f.key}>
            <label htmlFor={`demo-${f.key}`} className="mb-1.5 block text-[15px] font-semibold">{f.label}</label>
            <input
              id={`demo-${f.key}`}
              type={f.type}
              inputMode={f.inputMode}
              autoComplete={f.autoComplete}
              maxLength={f.maxLength}
              value={form[f.key]}
              onChange={(e) => setForm({ ...form, [f.key]: e.target.value })}
              aria-invalid={!!errors[f.key]}
              aria-describedby={errors[f.key] ? `demo-${f.key}-error` : undefined}
              className={`h-12 w-full rounded-[10px] border-2 bg-white px-3.5 text-base text-[var(--color-ink)] focus-visible:outline-[3px] focus-visible:outline-[var(--lw-lit)] ${errors[f.key] ? 'border-[#F0907F]' : 'border-white'}`}
            />
            {errors[f.key] && <p id={`demo-${f.key}-error`} className="mt-1.5 text-sm font-medium text-[#FFD5CC]">{errors[f.key]}</p>}
          </div>
        ))}
        <button type="submit" disabled={state === 'sending'}
          className="h-12 rounded-xl bg-[var(--lw-lit)] px-6 font-bold text-[var(--color-ink)] transition-colors hover:bg-[#FFD77A] focus-visible:outline-white disabled:opacity-70 sm:mt-[29px]">
          {state === 'sending' ? 'Sending' : 'Book a demo'}
        </button>
      </div>
      {failed && <p role="alert" className="mt-4 rounded-[10px] bg-[#FBE9E7] px-4 py-3 text-[15px] font-medium text-[#8F2A20]">{failed}</p>}
      <p className="mt-4 text-sm text-[#D3E0D9]">
        We use these details only to contact you about ApartmentLedger. <a href="/privacy-policy.html" className="underline underline-offset-4">Privacy policy</a>
      </p>
    </form>
  );
};
