import React, { useState, useEffect } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import { LegalLine } from '../../components/LegalLine';
import { GPSCapture } from '../../components/GPSCapture';
import { EmailVerifyBox, PhoneVerifyBox, type Verified } from '../../components/VerifyBoxes';
import { useAppConfig } from '../../hooks/useAppConfig';
import { useInvite } from '../../hooks/useInvite';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { normalizeEmail, toE164 } from '../../services/validation';

export const ResidentRegistration: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';

  const [step, setStep] = useState<1 | 2 | 3>(1);
  const [locationMatch, setLocationMatch] = useState<'GREEN' | 'YELLOW' | 'RED' | null>(null);
  // FT5: PENDING_APPROVAL when the location check did not pass; the account cannot sign in yet.
  const [pending, setPending] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const [fullName, setFullName] = useState('');
  const { invite, inviteError } = useInvite(token);
  const email = invite?.maskedEmail ?? '';
  const [mobile, setMobile] = useState('');
  const [ownershipType, setOwnershipType] = useState('OWNER');
  const [moveInDate, setMoveInDate] = useState('');
  const [password, setPassword] = useState('');
  const [gps, setGps] = useState<{lat: number, lng: number, acc: number} | null>(null);
  const [skipLocation, setSkipLocation] = useState(false);
  // FX4: the email is proved with an emailed code; the mobile by SMS when the server requires it.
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

  const handleNext = (e: React.FormEvent) => {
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
    setStep(2);
  };

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!gps && !skipLocation) {
      setError('Capture your location, or choose to continue without it.');
      return;
    }
    setError('');
    setLoading(true);

    try {
      const response = await api.post('/residents/register', {
        token,
        fullName,
        mobile,
        ownershipType,
        moveInDate,
        password,
        // Without a location the server leaves the account waiting for the admin's approval.
        lat: gps?.lat,
        lng: gps?.lng,
        locationAccuracyM: gps ? Math.round(gps.acc) : undefined,
        emailVerificationToken: emailProof?.token,
        mobileVerificationToken: smsRequired ? mobileProof?.token : undefined,
      });
      setLocationMatch(response.data.locationMatch);
      setPending(response.data.status === 'PENDING_APPROVAL');
      setStep(3);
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
        <p className="text-[var(--color-neutral-600)] mb-4">{inviteError || 'You need a valid invitation link to register.'}</p>
        <Button onClick={() => navigate('/login')}>Go to Login</Button>
      </div>
    );
  }

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <div className="flex justify-between items-center mb-6">
        <div>
          <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Join your society</h2>
          <p className="text-[var(--color-neutral-500)]">Step {step} of 3</p>
        </div>
        <div className="flex gap-1">
          <div className={`h-2 w-8 rounded-full ${step >= 1 ? 'bg-[var(--color-primary-500)]' : 'bg-[var(--color-neutral-200)]'}`}></div>
          <div className={`h-2 w-8 rounded-full ${step >= 2 ? 'bg-[var(--color-primary-500)]' : 'bg-[var(--color-neutral-200)]'}`}></div>
          <div className={`h-2 w-8 rounded-full ${step >= 3 ? 'bg-[var(--color-primary-500)]' : 'bg-[var(--color-neutral-200)]'}`}></div>
        </div>
      </div>

      {error && (
        <div className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
          {error}
        </div>
      )}

      {step === 1 && (
        <form onSubmit={handleNext} className="space-y-4">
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
          
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Ownership Type</label>
            <select 
              className="w-full rounded-lg border border-[var(--color-neutral-300)] px-4 py-2 text-[var(--color-neutral-900)] bg-white focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent outline-none"
              value={ownershipType}
              onChange={e => setOwnershipType(e.target.value)}
            >
              <option value="OWNER">Owner</option>
              <option value="TENANT">Tenant</option>
              <option value="FAMILY">Family Member</option>
            </select>
          </div>

          <Input label="Move-in date" type="date" value={moveInDate} onChange={e => setMoveInDate(e.target.value)} required />
          <PasswordInput label="Create password" value={password} onChange={e => setPassword(e.target.value)} required minLength={8} />

          <div className="pt-4 flex justify-end">
            <Button type="submit">Continue to Location</Button>
          </div>
        </form>
      )}

      {step === 2 && (
        <form onSubmit={handleRegister} className="space-y-4">
          <div className="mb-6">
            {gps ? (
              <div className="p-4 bg-[var(--color-accent-50)] border border-[var(--color-accent-200)] rounded-lg flex flex-col items-center">
                <svg xmlns="http://www.w3.org/2000/svg" className="h-10 w-10 text-[var(--color-accent-600)] mb-2" viewBox="0 0 20 20" fill="currentColor">
                  <path fillRule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zm3.707-9.293a1 1 0 00-1.414-1.414L9 10.586 7.707 9.293a1 1 0 00-1.414 1.414l2 2a1 1 0 001.414 0l4-4z" clipRule="evenodd" />
                </svg>
                <p className="text-[var(--color-accent-800)] font-medium text-center">Location captured. It is checked when you register.</p>
                <p className="text-[var(--color-accent-600)] text-sm mt-1">Accuracy: {Math.round(gps.acc)}m</p>
                <button type="button" onClick={() => setGps(null)} className="mt-4 text-sm font-medium text-[var(--color-neutral-500)] hover:text-[var(--color-neutral-700)] underline">Retake</button>
              </div>
            ) : skipLocation ? (
              <div className="p-4 bg-[#FBF3DC] border border-[#EADBA8] rounded-lg text-center text-[#8A6D1E]">
                <p>Without your location, your society admin has to approve your account before you can sign in.</p>
                <button type="button" onClick={() => setSkipLocation(false)} className="mt-3 text-sm font-medium underline">Use my location instead</button>
              </div>
            ) : (
              <>
                <GPSCapture onCapture={(lat, lng, acc) => setGps({lat, lng, acc})} />
                <div className="mt-3 text-center">
                  <button type="button" onClick={() => setSkipLocation(true)} className="text-sm font-medium text-[var(--color-neutral-600)] underline">Continue without location</button>
                </div>
              </>
            )}
          </div>

          <div className="pt-4 flex justify-between items-center">
            <button type="button" onClick={() => setStep(1)} className="text-sm font-medium text-[var(--color-neutral-600)] hover:text-[var(--color-neutral-900)]">Back</button>
            <Button type="submit" isLoading={loading} disabled={!gps && !skipLocation}>Complete Registration</Button>
          </div>
          <LegalLine />
        </form>
      )}

      {step === 3 && (
        <div className="text-center animate-in fade-in slide-in-from-bottom-4 duration-500 space-y-6">
          {pending && (
            <div className="bg-[#FBF3DC] border border-[#EADBA8] rounded-[var(--radius-card)] p-6">
              <h3 className="text-xl font-bold text-[#8A6D1E] mb-2">Waiting for approval</h3>
              <p className="text-[#8A6D1E]">Your account is waiting for approval because the location check did not pass. We will email you when it is approved; you can sign in after that.</p>
            </div>
          )}

          {!pending && locationMatch === 'GREEN' && (
            <div className="bg-[var(--color-action-soft)] border border-[#CFE3D7] rounded-[var(--radius-card)] p-6">
              <div className="bg-[#CFE3D7] p-3 rounded-full w-16 h-16 flex items-center justify-center mx-auto mb-4">
                <svg className="w-8 h-8 text-[var(--color-action)]" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M5 13l4 4L19 7" />
                </svg>
              </div>
              <h3 className="text-xl font-bold text-[var(--color-forest)] mb-2">Location verified</h3>
              <p className="text-[var(--color-forest)]">Your captured location perfectly matches the society's registered address.</p>
            </div>
          )}

          {!pending && locationMatch === 'YELLOW' && (
            <div className="bg-[#FBF3DC] border border-[#EADBA8] rounded-[var(--radius-card)] p-6">
              <div className="bg-[#F3E6BC] p-3 rounded-full w-16 h-16 flex items-center justify-center mx-auto mb-4">
                <svg className="w-8 h-8 text-[#8A6D1E]" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z" />
                </svg>
              </div>
              <h3 className="text-xl font-bold text-[#8A6D1E] mb-2">Location warning</h3>
              <p className="text-[#8A6D1E]">Your captured location was a little away from the society's address (within about 1 km). Your admin can see this.</p>
            </div>
          )}

          {!pending && locationMatch === 'RED' && (
            <div className="bg-[var(--color-danger-soft)] border border-[#F2C9C4] rounded-[var(--radius-card)] p-6">
              <div className="bg-[var(--color-danger-soft)] p-3 rounded-full w-16 h-16 flex items-center justify-center mx-auto mb-4">
                <svg className="w-8 h-8 text-[var(--color-danger)]" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z" />
                </svg>
              </div>
              <h3 className="text-xl font-bold text-[var(--color-overdue)] mb-2">Location alert</h3>
              <p className="text-[var(--color-danger)]">Your captured location was more than about 1 km from the society's address. Your admin can see this and may check with you.</p>
            </div>
          )}

          <div className="pt-4">
            <Button onClick={() => navigate('/login', { state: { message: pending
              ? 'Registration received. You can sign in once your society admin approves it.'
              : 'Resident registration successful! You can now login.' } })} className="w-full">
              Go to Login
            </Button>
          </div>
        </div>
      )}
    </div>
  );
};
