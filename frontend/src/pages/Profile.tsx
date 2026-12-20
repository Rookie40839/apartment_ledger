import React, { useEffect, useState } from 'react';
import { Button } from '../components/ui/Button';
import { Modal } from '../components/ui/Modal';
import { PasswordInput } from '../components/ui/PasswordInput';
import { useAuth } from '../contexts/AuthContext';
import api, { type TokenResponse } from '../services/api';
import { apiMessage } from '../services/errors';
import { useNavigate } from 'react-router-dom';
import { LogOut } from 'lucide-react';
import { PageHeader, Surface } from '../components/ui/Design';
import { Alert } from '../components/ui/Kit';
import { initialsOf } from '../services/format';
import { disableWebPush } from '../services/webPush';

interface Me {
  fullName?: string;
  email?: string;
  mobile?: string;
  role?: string;
  aptCode?: string;
  flatLabel?: string;
  societyName?: string;
}

/** A read-only detail shown like a filled field, as on the prototype's profile. */
const Field: React.FC<{ label: string; value?: string; mono?: boolean }> = ({ label, value, mono }) =>
  value ? (
    <div>
      <p className="text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">{label}</p>
      <p className={`h-12 px-3.5 flex items-center rounded-[var(--radius-input)] border border-[var(--color-border)] bg-[var(--color-page)]/50 text-[15px] text-[var(--color-text)] ${mono ? 'mono tracking-wide' : ''}`}>{value}</p>
    </div>
  ) : null;

/** FT6 parity: profile, change password and delete account, for residents and admins. */
export const Profile: React.FC = () => {
  const { login, logout } = useAuth();
  const navigate = useNavigate();
  const [me, setMe] = useState<Me | null>(null);
  const [loadError, setLoadError] = useState('');

  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [repeat, setRepeat] = useState('');
  const [pwError, setPwError] = useState('');
  const [pwDone, setPwDone] = useState('');
  const [pwLoading, setPwLoading] = useState(false);

  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deletePassword, setDeletePassword] = useState('');
  const [deleteError, setDeleteError] = useState('');
  const [deleteLoading, setDeleteLoading] = useState(false);

  useEffect(() => {
    api
      .get<Me>('/auth/me')
      .then((r) => setMe(r.data))
      .catch((e) => setLoadError(apiMessage(e, 'Could not load your profile.')));
  }, []);

  const changePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setPwError('');
    setPwDone('');
    if (next.length < 8) return setPwError('The new password needs at least 8 characters.');
    if (next !== repeat) return setPwError('The two new passwords do not match.');
    if (next === current) return setPwError('The new password must be different from the current one.');
    setPwLoading(true);
    try {
      // The server signs out every other device and returns a fresh session for this one.
      const res = await api.post<TokenResponse>('/auth/change-password', { currentPassword: current, newPassword: next });
      login(res.data);
      setCurrent('');
      setNext('');
      setRepeat('');
      setPwDone('Password changed. Other devices have been signed out.');
    } catch (err) {
      setPwError(apiMessage(err, 'Could not change the password.'));
    } finally {
      setPwLoading(false);
    }
  };

  const deleteAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    setDeleteError('');
    setDeleteLoading(true);
    try {
      await api.post('/auth/delete-account', { password: deletePassword });
      // Signing out sends ProtectedRoute to /login, which shows this message. logout() also asks the
      // server to clear the refresh cookie.
      logout('Your account was deleted.');
    } catch (err) {
      setDeleteError(apiMessage(err, 'Could not delete the account.'));
      setDeleteLoading(false);
    }
  };

  const signOut = async () => {
    await disableWebPush();
    logout();
    navigate('/login');
  };

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Account" title="Profile" subtitle="Your details, apartment code and account settings." />
      <div className="grid gap-5 lg:grid-cols-2 items-start">
        <div className="space-y-5">
          <Surface i={1}>
            {loadError && <Alert>{loadError}</Alert>}
            {!me && !loadError && <p className="text-sm text-[var(--color-text-muted)]">Loading...</p>}
            {me && (
              <div className="flex items-center gap-4">
                <span className="w-14 h-14 rounded-full bg-[var(--color-action-soft)] text-[var(--color-forest)] grid place-items-center text-lg font-bold" aria-hidden="true">
                  {initialsOf(me.fullName)}
                </span>
                <div className="min-w-0">
                  <p className="text-[19px] font-bold text-[var(--color-text)] truncate">{me.fullName}</p>
                  <p className="text-[13px] text-[var(--color-text-muted)] truncate">
                    {[me.role === 'RESIDENT' ? (me.flatLabel ? `Flat ${me.flatLabel}` : 'Resident') : (me.role ?? '').replace('_', ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()), me.societyName].filter(Boolean).join(' · ')}
                  </p>
                </div>
              </div>
            )}
          </Surface>
          {me && (
            <Surface i={2} className="space-y-4">
              <p className="eyebrow">Personal details</p>
              <Field label="Full name" value={me.fullName} />
              <div>
                <Field label="Email" value={me.email} />
                <p className="mt-1 text-xs text-[var(--color-text-muted)]">To change your email, contact the admin.</p>
              </div>
              <Field label="Mobile" value={me.mobile} />
              <Field label="Apartment code" value={me.aptCode} mono />
            </Surface>
          )}
        </div>

        <div className="space-y-5">
          <Surface i={3}>
            <form className="space-y-4" onSubmit={changePassword}>
              <p className="eyebrow">Change password</p>
              {pwError && <Alert>{pwError}</Alert>}
              {pwDone && <Alert kind="success">{pwDone}</Alert>}
              <PasswordInput label="Current password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} required />
              <PasswordInput label="New password" autoComplete="new-password" minLength={8} value={next} onChange={(e) => setNext(e.target.value)} required />
              <p className="text-xs text-[var(--color-text-muted)] -mt-2">At least 8 characters.</p>
              <PasswordInput label="Confirm new password" autoComplete="new-password" minLength={8} value={repeat} onChange={(e) => setRepeat(e.target.value)} required />
              <Button type="submit" variant="secondary" className="w-full" isLoading={pwLoading}>Update password</Button>
            </form>
          </Surface>

          <button
            type="button"
            onClick={signOut}
            className="al-enter w-full h-12 inline-flex items-center justify-center gap-2 rounded-[var(--radius-button)] bg-[var(--color-danger-soft)] text-[var(--color-danger)] font-semibold hover:bg-[#F6D8D4] transition-colors"
          >
            <LogOut size={18} aria-hidden="true" /> Log out
          </button>

          <Surface i={4} className="space-y-3">
            <p className="eyebrow text-[var(--color-danger)]">Delete account</p>
            <p className="text-sm text-[var(--color-text-muted)]">
              Your personal details are removed and you are signed out everywhere. Bills, payments and ledger entries stay with the
              flat, because the society must keep its accounts.
            </p>
            <Button variant="danger" size="sm" onClick={() => setDeleteOpen(true)}>Delete my account</Button>
          </Surface>
        </div>
      </div>

      <Modal isOpen={deleteOpen} onClose={() => !deleteLoading && setDeleteOpen(false)} title="Delete your account?">
        <form onSubmit={deleteAccount} className="space-y-4">
          <p className="text-sm text-[var(--color-text-muted)]">This cannot be undone. Enter your password to confirm.</p>
          {deleteError && <Alert>{deleteError}</Alert>}
          <PasswordInput label="Password" autoComplete="current-password" value={deletePassword} onChange={(e) => setDeletePassword(e.target.value)} required />
          <div className="flex justify-end gap-2">
            <Button type="button" variant="ghost" onClick={() => setDeleteOpen(false)} disabled={deleteLoading}>Cancel</Button>
            <Button type="submit" variant="danger" isLoading={deleteLoading}>Delete account</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
};
