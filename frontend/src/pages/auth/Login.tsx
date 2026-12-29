import React, { useState } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { KeyRound, Smartphone } from 'lucide-react';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import { AuthTabs } from '../../components/AuthTabs';
import { OTPInput } from '../../components/OTPInput';
import { useAuth } from '../../contexts/AuthContext';
import api, { type TokenResponse } from '../../services/api';
import { SIGN_IN_TAB_KEY, signInTab } from '../../services/authTabs';
import { apiCode, apiMessage, isAccountStatusCode } from '../../services/errors';

type LoginMode = 'password' | 'otp';

/** `platform`: the platform team's own address, the same form without the tabs. */
export const Login: React.FC<{ platform?: boolean }> = ({ platform = false }) => {
  const navigate = useNavigate();
  const location = useLocation();
  const { login } = useAuth();
  const [params] = useSearchParams();
  const tab = signInTab(params.get('as'), localStorage.getItem(SIGN_IN_TAB_KEY));

  const [mode, setMode] = useState<LoginMode>('password');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState<string>(location.state?.message || '');
  const [loading, setLoading] = useState(false);
  const [otpSent, setOtpSent] = useState(false);
  const [otpKey, setOtpKey] = useState(0); // remounts the code boxes to clear them

  const signedIn = (tokens: TokenResponse) => {
    login(tokens);
    if (platform) return; // SignedOutOnly sends them on, by role
    localStorage.setItem(SIGN_IN_TAB_KEY, tab);
    navigate(tokens.userType === 'ADMIN' ? '/admin/dashboard' : '/dashboard');
  };

  /** FT5: a refused sign-in for an account waiting for approval (or rejected) gets its own page. */
  const handleFailure = (err: unknown, fallback: string) => {
    const code = apiCode(err);
    if (isAccountStatusCode(code)) {
      navigate(`/account-status?code=${encodeURIComponent(code!)}`);
      return;
    }
    setError(apiMessage(err, fallback));
  };

  const handlePasswordLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccessMsg('');
    setLoading(true);
    try {
      const response = await api.post<TokenResponse>('/auth/login', { email, password });
      signedIn(response.data);
    } catch (err) {
      handleFailure(err, 'Invalid email or password.');
    } finally {
      setLoading(false);
    }
  };

  const handleSendOtp = async (e?: React.FormEvent) => {
    e?.preventDefault();
    if (!email) {
      setError('Enter your email address.');
      return;
    }
    setError('');
    setSuccessMsg('');
    setLoading(true);
    try {
      // The answer is the same whether or not the account exists.
      await api.post('/auth/otp/send', { identifier: email, purpose: 'LOGIN' });
      setOtpSent(true);
      setOtpKey((k) => k + 1);
    } catch (err) {
      setError(apiMessage(err, 'Could not send the code.'));
    } finally {
      setLoading(false);
    }
  };

  const handleOtpLogin = async (otp: string) => {
    if (loading) return;
    setError('');
    setLoading(true);
    try {
      const response = await api.post<TokenResponse>('/auth/otp/login', { identifier: email, otp });
      signedIn(response.data);
    } catch (err) {
      setOtpKey((k) => k + 1);
      handleFailure(err, 'That code is wrong or has expired.');
    } finally {
      setLoading(false);
    }
  };

  const switchMode = (m: LoginMode) => {
    setMode(m);
    setError('');
    setOtpSent(false);
  };

  const errorBox = error && <div className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]" role="alert">{error}</div>;

  return (
    <div>
      {!platform && <AuthTabs active={tab} />}

      <h2 className="text-[30px] leading-tight font-bold tracking-tight text-[var(--color-text)] al-enter">Welcome back</h2>
      <p className="mt-1 mb-4 text-[15px] text-[var(--color-neutral-600)] al-enter" style={{ '--al-i': 1 } as React.CSSProperties}>
        {mode === 'password' ? "Log in to see your flat's dues, ledger and society updates." : 'We will email you a 6-digit code to log in.'}
      </p>

      {successMsg && (
        <div className="mb-4 p-3 text-sm bg-[var(--color-action-soft)] text-[var(--color-forest)] border border-[#B3D4C2] rounded-[var(--radius-input)]" role="status">{successMsg}</div>
      )}
      {errorBox}

      <div className="card p-5 al-enter" style={{ '--al-i': 2 } as React.CSSProperties}>
        {mode === 'password' && (
          <form onSubmit={handlePasswordLogin} className="space-y-4">
            <Input
              label="Email"
              type="email"
              autoComplete="username"
              placeholder="priya.rao@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
            <div className="space-y-2">
              <PasswordInput
                label="Password"
                autoComplete="current-password"
                placeholder="Your password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />
              <div className="flex justify-end">
                <Link to="/forgot-password" state={{ email }} className="text-sm font-semibold text-[var(--color-action)] hover:underline">
                  Forgot password?
                </Link>
              </div>
            </div>
            <Button type="submit" className="w-full !bg-[var(--color-action)] hover:!bg-[var(--color-forest)]" isLoading={loading}>Log in</Button>
          </form>
        )}

        {mode === 'otp' && (
          <div className="space-y-4">
            {!otpSent ? (
              <form onSubmit={handleSendOtp} className="space-y-4">
                <Input
                  label="Email"
                  type="email"
                  autoComplete="username"
                  placeholder="Your registered email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  required
                />
                <Button type="submit" className="w-full !bg-[var(--color-action)] hover:!bg-[var(--color-forest)]" isLoading={loading}>Email me a code</Button>
              </form>
            ) : (
              <>
                <p className="text-sm text-[var(--color-neutral-600)]">
                  If <span className="font-semibold">{email}</span> has an account, we sent it a 6-digit code. Enter it below.
                </p>
                <div className="flex justify-center">
                  <OTPInput key={otpKey} length={6} onComplete={handleOtpLogin} isLoading={loading} />
                </div>
                <div className="flex justify-between text-sm font-semibold">
                  <button type="button" onClick={() => setOtpSent(false)} className="text-[var(--color-action)] hover:underline">
                    Use a different email
                  </button>
                  <button type="button" onClick={() => handleSendOtp()} disabled={loading} className="text-[var(--color-action)] hover:underline">
                    Send a new code
                  </button>
                </div>
              </>
            )}
          </div>
        )}
      </div>

      <div className="flex items-center gap-3 my-4 text-[11px] font-mono tracking-wider text-[var(--color-neutral-500)]" aria-hidden="true">
        <span className="h-px flex-1 bg-[var(--color-border)]" />OR<span className="h-px flex-1 bg-[var(--color-border)]" />
      </div>
      <button
        type="button"
        onClick={() => switchMode(mode === 'password' ? 'otp' : 'password')}
        className="card w-full py-3 flex items-center justify-center gap-2 text-sm font-semibold text-[var(--color-text)] card-hover transition-transform active:scale-[0.99]"
      >
        {mode === 'password' ? <><Smartphone size={16} aria-hidden="true" /> Email OTP instead</> : <><KeyRound size={16} aria-hidden="true" /> Use password instead</>}
      </button>
    </div>
  );
};
