import React, { useState, useEffect } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import { LegalLine } from '../../components/LegalLine';
import { EmailVerifyBox, PhoneVerifyBox, type Verified } from '../../components/VerifyBoxes';
import { useAppConfig } from '../../hooks/useAppConfig';
import { useInvite } from '../../hooks/useInvite';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { normalizeEmail, toE164 } from '../../services/validation';

export const AdminRegistration: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  
  const [fullName, setFullName] = useState('');
  const { invite, inviteError } = useInvite(token);
  const email = invite?.maskedEmail ?? '';
  const [mobile, setMobile] = useState('');
  const [password, setPassword] = useState('');
  const [emailProof, setEmailProof] = useState<Verified | null>(null);
  const [mobileProof, setMobileProof] = useState<Verified | null>(null);
  const config = useAppConfig();
  const smsRequired = config?.smsVerificationRequired ?? false;
  const emailOk = emailProof?.value === normalizeEmail(email);
  const mobileOk = !smsRequired || mobileProof?.value === toE164(mobile);

  useEffect(() => {
    if (!token) {
      setError('Invalid or missing invite token.');
    }
  }, [token]);

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!emailOk) {
      setError('Verify your email address first.');
      return;
    }
    if (!mobileOk) {
      setError('Verify your mobile number first.');
      return;
    }
    setError('');
    setLoading(true);

    try {
      const response = await api.post('/admin/register', {
        token,
        fullName,
        mobile,
        password,
        emailVerificationToken: emailProof?.token,
        mobileVerificationToken: smsRequired ? mobileProof?.token : undefined,
      });
      // W6: every staff account waits for a society admin to approve it.
      if (response.data?.status === 'PENDING_APPROVAL') {
        navigate('/account-status?code=ACCOUNT_PENDING_APPROVAL');
      } else {
        navigate('/login', { state: { message: 'Registration successful! Please login.' } });
      }
    } catch (err) {
      setError(apiMessage(err, 'Registration failed.'));
    } finally {
      setLoading(false);
    }
  };

  if (!token || inviteError) {
    return (
      <div className="text-center">
        <h2 className="text-xl font-bold text-[var(--color-danger)] mb-2">Invalid link</h2>
        <p className="text-[var(--color-neutral-600)] mb-4">{inviteError || 'You need a valid invitation link to register as an admin.'}</p>
        <Button onClick={() => navigate('/login')}>Go to Login</Button>
      </div>
    );
  }

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Join as admin</h2>
      <p className="text-[var(--color-neutral-500)] mb-6">Complete your account setup.</p>

      {error && (
        <div className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
          {error}
        </div>
      )}

      <form onSubmit={handleRegister} className="space-y-4">
        <Input label="Full name" value={fullName} onChange={e => setFullName(e.target.value)} required />
        <div>
          <Input label="Email" value={email} readOnly className="opacity-70" />
          <p className="mt-1 text-xs text-[var(--color-neutral-600)]">Your invite is for this email address, so only it can register.</p>
          {invite && <EmailVerifyBox email={email} inviteToken={token} onChange={setEmailProof} />}
        </div>
        <div>
          <Input label="Mobile number" type="tel" autoComplete="tel" value={mobile} onChange={e => setMobile(e.target.value)} required />
          {smsRequired && <PhoneVerifyBox mobile={mobile} onChange={setMobileProof} />}
        </div>
        <PasswordInput label="Password" value={password} onChange={e => setPassword(e.target.value)} required minLength={8} />

        <Button type="submit" className="w-full mt-4" isLoading={loading}>
          Complete Registration
        </Button>
        <LegalLine />
      </form>
    </div>
  );
};
