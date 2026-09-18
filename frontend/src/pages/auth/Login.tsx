import React, { useState } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import { OTPInput } from '../../components/OTPInput';
import { useAuth } from '../../contexts/AuthContext';
import api from '../../services/api';

type LoginMode = 'password' | 'otp';

export const Login: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { login } = useAuth();
  
  const [mode, setMode] = useState<LoginMode>('password');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState(location.state?.message || '');
  const [loading, setLoading] = useState(false);
  const [otpSent, setOtpSent] = useState(false);

  const handlePasswordLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccessMsg('');
    setLoading(true);

    try {
      const response = await api.post('/auth/login', { email, password });
      login(response.data);
      // Redirect based on role
      if (response.data.userType === 'ADMIN') {
        navigate('/admin/dashboard');
      } else {
        navigate('/dashboard');
      }
    } catch (err: any) {
      setError(err.response?.data?.message || 'Invalid credentials');
    } finally {
      setLoading(false);
    }
  };

  const handleSendOtp = async () => {
    if (!email) {
      setError('Please enter your email or mobile');
      return;
    }
    setError('');
    setLoading(true);
    try {
      await api.post('/auth/otp/send', { identifier: email, purpose: 'LOGIN' });
      setOtpSent(true);
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to send OTP');
    } finally {
      setLoading(false);
    }
  };

  const handleVerifyOtp = async (otp: string) => {
    setError('');
    setLoading(true);
    try {
      // In a real flow, OTP verify returns a short-lived token to complete login or directly returns the auth tokens if user exists
      // Assuming our backend auth/otp/verify doesn't directly return the full token pair in Phase 1 specs. 
      // Wait, BS-01 says OTP is for resident registration and password change primarily, but UI specs say OTP tab for login.
      // If we implemented it fully, verifyOtp would return TokenResponse. For now, simulate.
      const verifyRes = await api.post('/auth/otp/verify', { identifier: email, purpose: 'LOGIN', otp });
      if (verifyRes.data.verified) {
        // Need to fetch actual tokens. Since Phase 1 backend login only explicitly supports email+password for admins, 
        // we might mock this or show a message.
        setError('OTP login fully supported in Phase 2 for Residents. Please use password.');
        setOtpSent(false);
      }
    } catch (err: any) {
      setError(err.response?.data?.message || 'Invalid OTP');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Welcome back</h2>
      <p className="text-[var(--color-neutral-500)] mb-6">Enter your details to access your account.</p>

      {/* Tabs */}
      <div className="flex p-1 bg-[var(--color-neutral-100)] rounded-lg mb-6">
        <button
          className={`flex-1 py-2 text-sm font-medium rounded-md transition-all ${mode === 'password' ? 'bg-white text-[var(--color-primary-600)] shadow-sm' : 'text-[var(--color-neutral-500)] hover:text-[var(--color-neutral-700)]'}`}
          onClick={() => { setMode('password'); setError(''); }}
        >
          Password
        </button>
        <button
          className={`flex-1 py-2 text-sm font-medium rounded-md transition-all ${mode === 'otp' ? 'bg-white text-[var(--color-primary-600)] shadow-sm' : 'text-[var(--color-neutral-500)] hover:text-[var(--color-neutral-700)]'}`}
          onClick={() => { setMode('otp'); setError(''); }}
        >
          OTP
        </button>
      </div>

      {successMsg && (
        <div className="mb-4 p-3 bg-green-50 text-green-700 text-sm rounded-lg border border-green-200">
          {successMsg}
        </div>
      )}

      {error && (
        <div className="mb-4 p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200">
          {error}
        </div>
      )}

      {mode === 'password' && (
        <form onSubmit={handlePasswordLogin} className="space-y-4">
          <Input 
            label="Email Address" 
            type="email" 
            placeholder="admin@society.com"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required 
          />
          <div className="space-y-1">
            <PasswordInput 
              label="Password" 
              placeholder="••••••••"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required 
            />
            <div className="flex justify-end">
              <a href="#" className="text-sm font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]">Forgot password?</a>
            </div>
          </div>
          <Button type="submit" className="w-full mt-2" isLoading={loading}>
            Sign In
          </Button>
        </form>
      )}

      {mode === 'otp' && (
        <div className="space-y-4">
          {!otpSent ? (
            <>
              <Input 
                label="Email or Mobile" 
                placeholder="Enter registered email or mobile"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
              <Button type="button" className="w-full mt-2" onClick={handleSendOtp} isLoading={loading}>
                Send OTP
              </Button>
            </>
          ) : (
            <>
              <p className="text-sm text-[var(--color-neutral-600)] mb-4">
                Enter the 6-digit code sent to <span className="font-semibold">{email}</span>
              </p>
              <div className="flex justify-center mb-6">
                <OTPInput length={6} onComplete={handleVerifyOtp} isLoading={loading} />
              </div>
              <div className="text-center">
                <button 
                  type="button" 
                  onClick={() => setOtpSent(false)} 
                  className="text-sm font-medium text-[var(--color-primary-600)] hover:text-[var(--color-primary-700)]"
                >
                  Use a different number
                </button>
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
};
