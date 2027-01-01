import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { Button } from '../../components/ui/Button';
import { LegalLine } from '../../components/LegalLine';
import { GPSCapture } from '../../components/GPSCapture';
import { EmailVerifyBox, type Verified } from '../../components/VerifyBoxes';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { normalizeEmail } from '../../services/validation';

export const SocietyRegistration: React.FC = () => {
  const navigate = useNavigate();
  const [step, setStep] = useState<1 | 2>(1);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  // Society State
  const [name, setName] = useState('');
  const [street, setStreet] = useState('');
  const [city, setCity] = useState('');
  const [state, setState] = useState('');
  const [pin, setPin] = useState('');
  const [flatCount, setFlatCount] = useState('');
  const [gps, setGps] = useState<{lat: number, lng: number, acc: number} | null>(null);

  // Admin State
  const [adminName, setAdminName] = useState('');
  const [adminEmail, setAdminEmail] = useState('');
  const [adminMobile, setAdminMobile] = useState('');
  const [adminPassword, setAdminPassword] = useState('');
  // FX4: the society register request carries only an email proof (no SMS step).
  const [emailProof, setEmailProof] = useState<Verified | null>(null);

  const handleNext = (e: React.FormEvent) => {
    e.preventDefault();
    if (!gps) {
      setError('Please capture the society location');
      return;
    }
    setError('');
    setStep(2);
  };

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    if (emailProof?.value !== normalizeEmail(adminEmail)) {
      setError('Verify your email address first.');
      return;
    }
    setError('');
    setLoading(true);

    try {
      const response = await api.post('/societies/register', {
        name,
        addressStreet: street,
        addressCity: city,
        addressState: state,
        addressPin: pin,
        lat: gps?.lat,
        lng: gps?.lng,
        locationAccuracyM: gps ? Math.round(gps.acc) : undefined,
        flatCountApprox: parseInt(flatCount),
        adminName,
        adminEmail,
        adminMobile,
        adminPassword,
        emailVerificationToken: emailProof.token,
      });
      // FT5: a society without an accurate location waits for a platform admin to approve it.
      if (response.data?.status === 'PENDING_APPROVAL') {
        navigate('/account-status?code=ACCOUNT_PENDING_APPROVAL');
      } else {
        navigate('/login', { state: { message: 'Registration successful! Please login with your admin account.' } });
      }
    } catch (err) {
      setError(apiMessage(err, 'Failed to register society.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="animate-in fade-in slide-in-from-bottom-4 duration-500">
      <div className="flex justify-between items-center mb-6">
        <div>
          <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-1">Register a society</h2>
          <p className="text-[var(--color-neutral-500)]">Step {step} of 2</p>
        </div>
        <div className="flex gap-1">
          <div className={`h-2 w-8 rounded-full ${step >= 1 ? 'bg-[var(--color-primary-500)]' : 'bg-[var(--color-neutral-200)]'}`}></div>
          <div className={`h-2 w-8 rounded-full ${step >= 2 ? 'bg-[var(--color-primary-500)]' : 'bg-[var(--color-neutral-200)]'}`}></div>
        </div>
      </div>

      {error && (
        <div className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
          {error}
        </div>
      )}

      {step === 1 && (
        <form onSubmit={handleNext} className="space-y-4">
          <Input label="Society name" placeholder="e.g. Green Valley Apartments" value={name} onChange={e => setName(e.target.value)} required />
          <Input label="Street address" value={street} onChange={e => setStreet(e.target.value)} required />
          <div className="grid grid-cols-2 gap-4">
            <Input label="City" value={city} onChange={e => setCity(e.target.value)} required />
            <Input label="State" value={state} onChange={e => setState(e.target.value)} required />
          </div>
          <div className="grid grid-cols-2 gap-4">
            <Input label="PIN code" maxLength={6} value={pin} onChange={e => setPin(e.target.value)} required />
            <Input label="Number of flats (approximate)" type="number" min="1" value={flatCount} onChange={e => setFlatCount(e.target.value)} required />
          </div>
          
          <div className="pt-2">
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Society Location GPS</label>
            {gps ? (
              <div className="p-4 bg-[var(--color-accent-50)] border border-[var(--color-accent-200)] rounded-lg flex items-center justify-between">
                <span className="text-[var(--color-accent-800)] text-sm font-medium flex items-center">
                  <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-2" viewBox="0 0 20 20" fill="currentColor">
                    <path fillRule="evenodd" d="M16.707 5.293a1 1 0 010 1.414l-8 8a1 1 0 01-1.414 0l-4-4a1 1 0 011.414-1.414L8 12.586l7.293-7.293a1 1 0 011.414 0z" clipRule="evenodd" />
                  </svg>
                  Location Captured (Acc: {Math.round(gps.acc)}m)
                </span>
                <button type="button" onClick={() => setGps(null)} className="text-[var(--color-accent-600)] hover:text-[var(--color-accent-800)] text-sm">Retake</button>
              </div>
            ) : (
              <GPSCapture onCapture={(lat, lng, acc) => setGps({lat, lng, acc})} />
            )}
          </div>

          <div className="pt-4 flex justify-between items-center">
            <Link to="/login" className="text-sm font-medium text-[var(--color-action)] hover:underline">Back to login</Link>
            <Button type="submit">Continue to Step 2</Button>
          </div>
        </form>
      )}

      {step === 2 && (
        <form onSubmit={handleRegister} className="space-y-4">
          <Input label="Your full name (super admin)" value={adminName} onChange={e => setAdminName(e.target.value)} required />
          <div>
            <Input label="Email" type="email" autoComplete="email" value={adminEmail} onChange={e => setAdminEmail(e.target.value)} required />
            <EmailVerifyBox email={adminEmail} onChange={setEmailProof} />
          </div>
          <Input label="Mobile number" value={adminMobile} onChange={e => setAdminMobile(e.target.value)} required />
          <PasswordInput label="Password" value={adminPassword} onChange={e => setAdminPassword(e.target.value)} required minLength={8} />

          <div className="pt-4 flex justify-between items-center">
            <button type="button" onClick={() => setStep(1)} className="text-sm font-medium text-[var(--color-neutral-600)] hover:text-[var(--color-neutral-900)]">Back</button>
            <Button type="submit" isLoading={loading}>Complete Registration</Button>
          </div>
          <LegalLine />
        </form>
      )}
    </div>
  );
};
