import React, { useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import { OTPInput } from '../../components/OTPInput';
import { useAuth } from '../../contexts/AuthContext';
import api, { type TokenResponse } from '../../services/api';
import { apiCode, apiMessage, isAccountStatusCode } from '../../services/errors';

type LoginMode = 'password' | 'otp';

export const Login: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { login } = useAuth();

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

  const tabClass = (m: LoginMode) =>
    `flex-1 py-2 text-sm font-medium rounded-md transition-all ${
      mode === m ? 'bg-white text-[var(--color-primary-600)] shadow-sm' : 'text-[var(--color-neutral-500)] hover:text-[var(--color-neutral-700)]'
    }`;

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Welcome back</h2>
      <p className="text-[var(--color-neutral-500)] mb-6">Enter your details to access your account.</p>

      <div className="flex p-1 bg-[var(--color-neutral-100)] rounded-lg mb-6">
        <button type="button" className={tabClass('password')} onClick={() => switchMode('password')}>Password</button>
        <button type="button" className={tabClass('otp')} onClick={() => switchMode('otp')}>Email code</button>
      </div>

      {successMsg && (
        <div className="mb-4 p-3 bg-green-50 text-green-700 text-sm rounded-lg border border-green-200" role="status">{successMsg}</div>
      )}
      {error && <div className="mb-4 p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200" role="alert">{error}</div>}

      {mode === 'password' && (
        <form onSubmit={handlePasswordLogin} className="space-y-4">
          <Input
            label="Email Address"
            type="email"
            autoComplete="username"
            placeholder="admin@society.com"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
          />
          <div className="space-y-1">
            <PasswordInput
              label="Password"
              autoComplete="current-password"
              placeholder="••••••••"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
            <div className="flex justify-end">
              <Link to="/forgot-password" state={{ email }} className="text-sm font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">
                Forgot password?
              </Link>
            </div>
          </div>
          <Button type="submit" className="w-full mt-2" isLoading={loading}>Sign In</Button>
        </form>
      )}

      {mode === 'otp' && (
        <div className="space-y-4">
          {!otpSent ? (
            <form onSubmit={handleSendOtp} className="space-y-4">
              <Input
                label="Email Address"
                type="email"
                autoComplete="username"
                placeholder="Your registered email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
              <Button type="submit" className="w-full mt-2" isLoading={loading}>Email me a code</Button>
            </form>
          ) : (
            <>
              <p className="text-sm text-[var(--color-neutral-600)] mb-4">
                If <span className="font-semibold">{email}</span> has an account, we sent it a 6-digit code. Enter it below.
              </p>
              <div className="flex justify-center mb-6">
                <OTPInput key={otpKey} length={6} onComplete={handleOtpLogin} isLoading={loading} />
              </div>
              <div className="flex justify-between text-sm font-medium">
                <button type="button" onClick={() => setOtpSent(false)} className="text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">
                  Use a different email
                </button>
                <button type="button" onClick={() => handleSendOtp()} disabled={loading} className="text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">
                  Send a new code
                </button>
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
};
