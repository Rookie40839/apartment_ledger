import React, { useEffect, useState } from 'react';
import { Button } from '../components/ui/Button';
import { Modal } from '../components/ui/Modal';
import { PasswordInput } from '../components/ui/PasswordInput';
import { useAuth } from '../contexts/AuthContext';
import api, { type TokenResponse } from '../services/api';
import { apiMessage } from '../services/errors';

interface Me {
  fullName?: string;
  email?: string;
  mobile?: string;
  role?: string;
  aptCode?: string;
  flatLabel?: string;
  societyName?: string;
}

const Field: React.FC<{ label: string; value?: string }> = ({ label, value }) =>
  value ? (
    <div className="flex justify-between py-2 border-b border-[var(--color-neutral-100)] text-sm">
      <span className="text-[var(--color-neutral-600)]">{label}</span>
      <span className="text-[var(--color-neutral-900)] font-medium">{value}</span>
    </div>
  ) : null;

const card = 'bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6 space-y-4';

/** FT6 parity: profile, change password and delete account, for residents and admins. */
export const Profile: React.FC = () => {
  const { login, logout } = useAuth();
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

  return (
    <div className="max-w-xl space-y-6">
      <div className={card}>
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Profile</h2>
        {loadError && <div className="p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200">{loadError}</div>}
        {!me && !loadError && <p className="text-sm text-[var(--color-neutral-500)]">Loading...</p>}
        {me && (
          <div>
            <Field label="Name" value={me.fullName} />
            <Field label="Email" value={me.email} />
            <Field label="Mobile" value={me.mobile} />
            <Field label="Role" value={me.role?.replace('_', ' ')} />
            <Field label="Society" value={me.societyName} />
            <Field label="Flat" value={me.flatLabel} />
            <Field label="Apartment code" value={me.aptCode} />
          </div>
        )}
      </div>

      <form className={card} onSubmit={changePassword}>
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Change password</h2>
        {pwError && <div className="p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200" role="alert">{pwError}</div>}
        {pwDone && <div className="p-3 bg-green-50 text-green-700 text-sm rounded-lg border border-green-200" role="status">{pwDone}</div>}
        <PasswordInput label="Current password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} required />
        <PasswordInput label="New password" autoComplete="new-password" minLength={8} value={next} onChange={(e) => setNext(e.target.value)} required />
        <PasswordInput label="Repeat new password" autoComplete="new-password" minLength={8} value={repeat} onChange={(e) => setRepeat(e.target.value)} required />
        <Button type="submit" isLoading={pwLoading}>Change password</Button>
      </form>

      <div className={`${card} border-red-200`}>
        <h2 className="text-lg font-semibold text-red-700">Delete account</h2>
        <p className="text-sm text-[var(--color-neutral-600)]">
          Your personal details are removed and you are signed out everywhere. Bills, payments and ledger entries stay with the
          flat, because the society must keep its accounts.
        </p>
        <Button variant="danger" onClick={() => setDeleteOpen(true)}>Delete my account</Button>
      </div>

      <Modal isOpen={deleteOpen} onClose={() => !deleteLoading && setDeleteOpen(false)} title="Delete your account?">
        <form onSubmit={deleteAccount} className="space-y-4">
          <p className="text-sm text-[var(--color-neutral-600)]">This cannot be undone. Enter your password to confirm.</p>
          {deleteError && <div className="p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200" role="alert">{deleteError}</div>}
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
