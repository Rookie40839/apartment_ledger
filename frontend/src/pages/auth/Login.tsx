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

      {/* Google SSO Placeholder */}
      <div className="mt-8">
        <div className="relative">
          <div className="absolute inset-0 flex items-center">
            <div className="w-full border-t border-[var(--color-neutral-200)]"></div>
          </div>
          <div className="relative flex justify-center text-sm">
            <span className="px-2 bg-white text-[var(--color-neutral-500)]">Or continue with</span>
          </div>
        </div>
        <div className="mt-6">
          <button type="button" className="w-full inline-flex justify-center py-2.5 px-4 border border-[var(--color-neutral-300)] rounded-lg shadow-sm bg-white text-sm font-medium text-[var(--color-neutral-700)] hover:bg-[var(--color-neutral-50)] focus:outline-none focus:ring-2 focus:ring-offset-2 focus:ring-[var(--color-primary-500)] transition-colors">
            <svg className="w-5 h-5 mr-2" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
              <path d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z" fill="#4285F4"/>
              <path d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z" fill="#34A853"/>
              <path d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z" fill="#FBBC05"/>
              <path d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z" fill="#EA4335"/>
            </svg>
            Google
          </button>
        </div>
      </div>
    </div>
  );
};
