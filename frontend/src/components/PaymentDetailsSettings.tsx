import React, { useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { useLoad } from '../hooks/useLoad';
import api from '../services/api';
import { apiMessage } from '../services/errors';
import { putPresigned } from '../services/files';
import {
  checkPaymentDetails, qrFileProblem, toForm, type PaymentDetails, type PaymentDetailsErrors, type PaymentDetailsForm,
} from '../services/paymentDetails';
import { canEditPaymentDetails } from '../services/permissions';
import { Button } from './ui/Button';
import { Alert, Field, Loading, Panel, Pill } from './ui/Kit';
import { inputCls } from './ui/styles';

const url = '/admin/settings/payment-details';

const Form: React.FC<{ saved: PaymentDetails; write: boolean; onSaved: (d: PaymentDetails) => void }> = ({ saved, write, onSaved }) => {
  const [form, setForm] = useState<PaymentDetailsForm>(() => toForm(saved));
  const [errors, setErrors] = useState<PaymentDetailsErrors>({});
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [busy, setBusy] = useState<'save' | 'upload' | null>(null);
  const [picked, setPicked] = useState<string | null>(null); // a local preview of a QR not saved yet

  useEffect(() => () => {
    if (picked) URL.revokeObjectURL(picked);
  }, [picked]);

  const changed = form.upiQrS3Key !== (saved.upiQrS3Key ?? '');
  const preview = !form.upiQrS3Key ? null : changed ? picked : saved.upiQrUrl;

  const field = (key: keyof PaymentDetailsForm, label: string, hint?: string, props: React.InputHTMLAttributes<HTMLInputElement> = {}) => (
    <div>
      <Field label={label} hint={hint}>
        <input className={inputCls} value={form[key]} onChange={(e) => setForm({ ...form, [key]: e.target.value })} autoComplete="off" {...props} />
      </Field>
      {errors[key] && <p className="text-xs text-[var(--color-danger)] mt-1" role="alert">{errors[key]}</p>}
    </div>
  );

  const upload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = ''; // so the same file can be chosen again
    if (!file) return;
    const problem = qrFileProblem(file);
    if (problem) return setMsg({ kind: 'error', text: problem });
    setBusy('upload');
    setMsg(null);
    try {
      const { data } = await api.get<{ url: string; s3Key: string }>(`${url}/qr-upload-url`, {
        params: { contentType: file.type, sizeBytes: file.size },
      });
      await putPresigned(data.url, file, file.type);
      setPicked(URL.createObjectURL(file));
      setForm((f) => ({ ...f, upiQrS3Key: data.s3Key }));
    } catch (err) {
      setMsg({ kind: 'error', text: apiMessage(err, 'Could not upload the QR image.') });
    } finally {
      setBusy(null);
    }
  };

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    const checked = checkPaymentDetails(form);
    setErrors(checked.errors);
    setMsg(null);
    if (!checked.request) return;
    setBusy('save');
    try {
      const { data } = await api.put<PaymentDetails>(url, checked.request);
      setForm(toForm(data));
      onSaved(data);
      setMsg({ kind: 'success', text: 'Payment details saved. Residents see them on their bills.' });
    } catch (err) {
      setMsg({ kind: 'error', text: apiMessage(err, 'Could not save the payment details.') });
    } finally {
      setBusy(null);
    }
  };

  return (
    <form onSubmit={save} className="space-y-4 max-w-2xl" noValidate>
      <p className="text-sm text-[var(--color-neutral-600)]">
        Residents pay this UPI ID or bank account directly and enter the UTR. Check every digit: the money goes wherever these details point.
      </p>
      {!write && <p className="text-sm text-[var(--color-neutral-600)]">Only an admin can change these.</p>}
      <fieldset disabled={!write || !!busy} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          {field('payeeName', 'Payee name', 'The name residents see in their UPI app')}
          {field('upiVpa', 'UPI ID', 'For example society@okaxis')}
          {field('bankAccountName', 'Bank account name')}
          {field('bankAccountNumber', 'Account number', undefined, { inputMode: 'numeric' })}
          {field('ifsc', 'IFSC', 'For example HDFC0001234')}
          {field('bankName', 'Bank name')}
        </div>

        <div className="space-y-2">
          <p className="text-sm font-medium text-[var(--color-neutral-700)]">UPI QR image</p>
          {preview ? (
            <img src={preview} alt="UPI QR code" className="w-40 h-40 object-contain border border-[var(--color-border)] rounded-lg" />
          ) : (
            <p className="text-sm text-[var(--color-neutral-500)]">No QR image.</p>
          )}
          {changed && <p className="text-xs text-[#6B5A1E]">Not saved yet. Save to show this change to residents.</p>}
          {write && (
            <div className="flex flex-wrap items-center gap-2">
              <input type="file" accept="image/png,image/jpeg" aria-label="Choose a UPI QR image" onChange={upload} className="text-sm max-w-full" />
              {form.upiQrS3Key && (
                <Button type="button" size="sm" variant="ghost" onClick={() => setForm({ ...form, upiQrS3Key: '' })}>Remove QR</Button>
              )}
            </div>
          )}
          {write && <p className="text-xs text-[var(--color-neutral-500)]">PNG or JPEG, up to 1 MB.</p>}
        </div>
      </fieldset>
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {write && <Button type="submit" isLoading={busy === 'save'} disabled={!!busy}>Save payment details</Button>}
    </form>
  );
};

/** W2: where residents pay. Saving replaces every field, so the form only shows once the saved values have loaded. */
export const PaymentDetailsSettings: React.FC = () => {
  const { role } = useAuth();
  const write = canEditPaymentDetails(role);
  const details = useLoad(async () => (await api.get<PaymentDetails>(url)).data);
  const { hash } = useLocation();
  const section = useRef<HTMLDivElement>(null);
  const loaded = !!details.data;

  // PAYMENT_DETAILS_LINK: the router does not scroll to a #fragment by itself.
  useEffect(() => {
    if (loaded && hash === '#payment-details') section.current?.scrollIntoView({ block: 'start' });
  }, [loaded, hash]);

  return (
    <div ref={section} id="payment-details" className="scroll-mt-24">
      <Panel title="Payment details" actions={!write && <Pill tone="blue">Read only</Pill>}>
        {details.error ? <Alert>{details.error}</Alert> : !details.data ? <Loading /> : (
          <Form saved={details.data} write={write} onSaved={details.setData} />
        )}
      </Panel>
    </div>
  );
};
