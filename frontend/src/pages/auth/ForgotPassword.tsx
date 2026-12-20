import React, { useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';

/** Forgot password: email a RESET_PASSWORD code, then set a new password with it. */
export const ForgotPassword: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState<string>(location.state?.email || '');
  const [codeSent, setCodeSent] = useState(false);
  const [otp, setOtp] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const [loading, setLoading] = useState(false);

  const sendCode = async (e?: React.FormEvent) => {
    e?.preventDefault();
    setError('');
    setLoading(true);
    try {
      await api.post('/auth/otp/send', { identifier: email, purpose: 'RESET_PASSWORD' });
      setCodeSent(true);
      setInfo(`If ${email} has an account, we sent it a 6-digit code.`);
    } catch (err) {
      setError(apiMessage(err, 'Could not send the code.'));
    } finally {
      setLoading(false);
    }
  };

  const reset = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    if (password.length < 8) {
      setError('The new password needs at least 8 characters.');
      return;
    }
    if (password !== confirm) {
      setError('The two passwords do not match.');
      return;
    }
    setLoading(true);
    try {
      await api.post('/auth/password/reset', { email, otp: otp.trim(), newPassword: password });
      navigate('/login', { state: { message: 'Password changed. Sign in with your new password.' } });
    } catch (err) {
      setError(apiMessage(err, 'That code is wrong or has expired.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Reset your password</h2>
      <p className="text-[var(--color-neutral-500)] mb-6">We will email you a code to set a new password.</p>

      {info && !error && <div className="mb-4 p-3 text-sm bg-[var(--color-action-soft)] text-[var(--color-forest)] border border-[#B3D4C2] rounded-[var(--radius-input)]" role="status">{info}</div>}
      {error && <div className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]" role="alert">{error}</div>}

      {!codeSent ? (
        <form onSubmit={sendCode} className="space-y-4">
          <Input label="Email" type="email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} required />
          <Button type="submit" className="w-full" isLoading={loading}>Email me a code</Button>
        </form>
      ) : (
        <form onSubmit={reset} className="space-y-4">
          <Input
            label="Code from the email"
            inputMode="numeric"
            autoComplete="one-time-code"
            maxLength={6}
            value={otp}
            onChange={(e) => setOtp(e.target.value.replace(/\D/g, ''))}
            required
          />
          <PasswordInput label="New password" autoComplete="new-password" minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} required />
          <PasswordInput label="Repeat new password" autoComplete="new-password" minLength={8} value={confirm} onChange={(e) => setConfirm(e.target.value)} required />
          <Button type="submit" className="w-full" isLoading={loading}>Set new password</Button>
          <button type="button" onClick={() => sendCode()} disabled={loading} className="w-full text-sm font-medium text-[var(--color-action)] hover:underline">
            Send a new code
          </button>
        </form>
      )}

      <div className="mt-6 text-center">
        <Link to="/login" className="text-sm font-medium text-[var(--color-action)] hover:underline">Back to sign in</Link>
      </div>
    </div>
  );
};
