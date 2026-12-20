import React, { useEffect, useId, useRef, useState } from 'react';
import api from '../services/api';
import { apiMessage, apiStatus } from '../services/errors';
import { FirebasePhoneVerifier, PhoneVerificationError } from '../services/phoneVerification';
import { normalizeEmail, toE164, validateEmail, validateMobile } from '../services/validation';

type Stage = 'idle' | 'sending' | 'codeSent' | 'confirming' | 'verified';

/** What a verify box reports up: the token for the value it was done for, or null. */
export interface Verified {
  value: string;
  token: string;
}

const Tick: React.FC<{ text: string }> = ({ text }) => (
  <p className="flex items-center gap-1.5 text-sm text-green-700 font-medium" role="status">
    <svg className="h-4 w-4" viewBox="0 0 20 20" fill="currentColor" aria-hidden="true">
      <path fillRule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zm3.707-9.293a1 1 0 00-1.414-1.414L9 10.586 7.707 9.293a1 1 0 00-1.414 1.414l2 2a1 1 0 001.414 0l4-4z" clipRule="evenodd" />
    </svg>
    {text}
  </p>
);

const smallBtn =
  'px-3 py-1.5 text-sm font-medium rounded-lg border border-[var(--color-primary-300)] text-[var(--color-primary-700)] hover:bg-[var(--color-primary-50)] disabled:opacity-50';

const CodeRow: React.FC<{
  label: string;
  busy: boolean;
  onConfirm: (code: string) => void;
  onResend: () => void;
}> = ({ label, busy, onConfirm, onResend }) => {
  const [code, setCode] = useState('');
  const id = useId();
  return (
    <div className="flex flex-wrap items-end gap-2">
      <div className="flex-1 min-w-[8rem]">
        <label htmlFor={id} className="block text-xs font-medium text-[var(--color-neutral-600)] mb-1">{label}</label>
        <input
          id={id}
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={6}
          value={code}
          onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
          className="w-full rounded-lg border border-[var(--color-neutral-300)] px-3 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)]"
        />
      </div>
      <button type="button" className={smallBtn} disabled={busy || code.length < 4} onClick={() => onConfirm(code)}>
        {busy ? 'Checking...' : 'Verify'}
      </button>
      <button type="button" className="text-sm font-medium text-[var(--color-neutral-600)] hover:text-[var(--color-neutral-900)]" disabled={busy} onClick={onResend}>
        Resend
      </button>
    </div>
  );
};

/**
 * FX4: proves an email on a registration form. The server emails a REGISTRATION code; the code is
 * traded for a token that goes with the registration. It only counts for the address it was done for.
 */
export const EmailVerifyBox: React.FC<{ email: string; inviteToken?: string; onChange: (v: Verified | null) => void }> = ({ email, inviteToken, onChange }) => {
  const [stage, setStage] = useState<Stage>('idle');
  const [error, setError] = useState('');
  const [doneFor, setDoneFor] = useState<string | null>(null);
  const normalized = normalizeEmail(email);
  const onChangeRef = useRef(onChange);
  useEffect(() => {
    onChangeRef.current = onChange;
  }, [onChange]);

  // Typing a different address drops the code or the verification.
  useEffect(() => {
    if (doneFor !== null && doneFor !== normalized) {
      setStage('idle');
      setError('');
      setDoneFor(null);
      onChangeRef.current(null);
    }
  }, [normalized, doneFor]);

  const send = async () => {
    const invalid = inviteToken ? null : validateEmail(email); // an invite's address is shown masked
    if (invalid) return setError(invalid);
    setStage('sending');
    setError('');
    try {
      if (inviteToken) await api.post(`/invite/${encodeURIComponent(inviteToken)}/email-code`);
      else await api.post('/auth/otp/send', { identifier: normalized, purpose: 'REGISTRATION' });
      setDoneFor(normalized);
      setStage('codeSent');
    } catch (e) {
      setStage('idle');
      setError(apiMessage(e, 'Could not send the code.'));
    }
  };

  const confirm = async (code: string) => {
    setStage('confirming');
    setError('');
    try {
      const res = inviteToken
        ? await api.post<{ verificationToken?: string }>(`/invite/${encodeURIComponent(inviteToken)}/email-code/verify`, { otp: code })
        : await api.post<{ verificationToken?: string }>('/auth/otp/verify', {
            identifier: normalized,
            purpose: 'REGISTRATION',
            otp: code,
          });
      const token = res.data.verificationToken;
      if (!token) throw new Error('no token');
      setStage('verified');
      onChangeRef.current({ value: normalized, token });
    } catch (e) {
      setStage('codeSent');
      setError(apiStatus(e) === 401 ? 'That code is wrong or has expired. Check it, or send a new one.' : apiMessage(e, 'Could not check the code.'));
    }
  };

  return (
    <div className="mt-2 space-y-1">
      {stage === 'verified' ? (
        <Tick text="Email verified" />
      ) : stage === 'codeSent' || stage === 'confirming' ? (
        <CodeRow label="Code from the email" busy={stage === 'confirming'} onConfirm={confirm} onResend={send} />
      ) : (
        <button type="button" className={smallBtn} disabled={stage === 'sending'} onClick={send}>
          {stage === 'sending' ? 'Sending...' : 'Email me a code'}
        </button>
      )}
      {error && <p className="text-xs text-[var(--color-danger)]" role="alert">{error}</p>}
    </div>
  );
};

/** Proves a mobile number by SMS (Firebase, invisible reCAPTCHA). Only shown when the server requires it. */
export const PhoneVerifyBox: React.FC<{ mobile: string; onChange: (v: Verified | null) => void }> = ({ mobile, onChange }) => {
  const buttonId = `sms-${useId().replace(/:/g, '')}`;
  const verifier = useRef<FirebasePhoneVerifier | null>(null);
  const [stage, setStage] = useState<Stage>('idle');
  const [error, setError] = useState('');
  const [doneFor, setDoneFor] = useState<string | null>(null);
  const e164 = toE164(mobile);
  const onChangeRef = useRef(onChange);
  useEffect(() => {
    onChangeRef.current = onChange;
  }, [onChange]);

  useEffect(() => {
    verifier.current = new FirebasePhoneVerifier(buttonId);
    return () => verifier.current?.dispose();
  }, [buttonId]);

  useEffect(() => {
    if (doneFor !== null && doneFor !== e164) {
      setStage('idle');
      setError('');
      setDoneFor(null);
      onChangeRef.current(null);
    }
  }, [e164, doneFor]);

  const send = async () => {
    const invalid = validateMobile(mobile);
    if (invalid) return setError(invalid);
    setStage('sending');
    setError('');
    try {
      await verifier.current!.sendCode(e164);
      setDoneFor(e164);
      setStage('codeSent');
    } catch (e) {
      setStage('idle');
      setError(e instanceof PhoneVerificationError ? e.message : 'Could not send the SMS.');
    }
  };

  const confirm = async (code: string) => {
    setStage('confirming');
    setError('');
    try {
      const token = await verifier.current!.confirm(code);
      setStage('verified');
      onChangeRef.current({ value: e164, token });
    } catch (e) {
      setStage('codeSent');
      setError(e instanceof PhoneVerificationError ? e.message : 'Could not check the code.');
    }
  };

  return (
    <div className="mt-2 space-y-1">
      {stage === 'verified' ? (
        <Tick text="Mobile number verified" />
      ) : stage === 'codeSent' || stage === 'confirming' ? (
        <CodeRow label="SMS code" busy={stage === 'confirming'} onConfirm={confirm} onResend={send} />
      ) : null}
      {/* The invisible reCAPTCHA is bound to this button; it stays mounted while codes are resent. */}
      <button
        id={buttonId}
        type="button"
        className={`${smallBtn} ${stage === 'idle' || stage === 'sending' ? '' : 'hidden'}`}
        disabled={stage === 'sending'}
        onClick={send}
      >
        {stage === 'sending' ? 'Sending...' : 'Send SMS code'}
      </button>
      {error && <p className="text-xs text-[var(--color-danger)]" role="alert">{error}</p>}
    </div>
  );
};
