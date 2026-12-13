import React, { useState, useEffect } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import api from '../../services/api';

export const AdminRegistration: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [mobile, setMobile] = useState('');
  const [password, setPassword] = useState('');

  // Ideally, we'd validate the token immediately on load via an API call, 
  // but for Phase 1 we'll validate on submit or mock it.
  useEffect(() => {
    if (!token) {
      setError('Invalid or missing invite token.');
    }
  }, [token]);

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);

    try {
      const response = await api.post('/admin/register', {
        token,
        fullName,
        email,
        mobile,
        password
      });
      // FT5: without a location the account waits for a society admin to approve it.
      const pending = response.data?.status === 'PENDING_APPROVAL';
      navigate('/login', { state: { message: pending
        ? 'Your account is waiting for approval because the location check did not pass. We will email you when it is approved; you can sign in after that.'
        : 'Registration successful! Please login.' } });
    } catch (err: any) {
      const data = err.response?.data;
      if (data?.errors) {
        const errorMessages = Object.entries(data.errors).map(([field, msg]) => `${field}: ${msg}`).join(', ');
        setError(`Validation failed: ${errorMessages}`);
      } else {
        setError(data?.message || 'Registration failed');
      }
    } finally {
      setLoading(false);
    }
  };

  if (!token) {
    return (
      <div className="text-center">
        <h2 className="text-xl font-bold text-red-600 mb-2">Invalid Link</h2>
        <p className="text-[var(--color-neutral-600)] mb-4">You need a valid invitation link to register as an admin.</p>
        <Button onClick={() => navigate('/login')}>Go to Login</Button>
      </div>
    );
  }

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Admin Registration</h2>
      <p className="text-[var(--color-neutral-500)] mb-6">Complete your account setup.</p>

      {error && (
        <div className="mb-4 p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200">
          {error}
        </div>
      )}

      <form onSubmit={handleRegister} className="space-y-4">
        <Input label="Full Name" value={fullName} onChange={e => setFullName(e.target.value)} required />
        <Input label="Email Address" type="email" value={email} onChange={e => setEmail(e.target.value)} required />
        <Input label="Mobile Number" value={mobile} onChange={e => setMobile(e.target.value)} required />
        <PasswordInput label="Password" value={password} onChange={e => setPassword(e.target.value)} required minLength={8} />

        <Button type="submit" className="w-full mt-4" isLoading={loading}>
          Complete Registration
        </Button>
      </form>
    </div>
  );
};
