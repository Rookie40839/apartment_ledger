import React, { useState, useEffect } from 'react';
import { PageHeader } from '../../components/ui/Design';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { flatLabel } from '../../services/format';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';

interface Invite {
  id: string;
  email: string;
  targetRole: string;
  flatId?: string;
  flatNumber?: string;
  preAssignedAptCode?: string;
  used: boolean;
  expiresAt: string;
  createdAt: string;
}

interface Flat {
  id: string;
  flatNumber: string;
  block?: string | null;
}

export const InviteManagement: React.FC = () => {
  const [invites, setInvites] = useState<Invite[]>([]);
  const [flats, setFlats] = useState<Flat[]>([]);
  const [flatsLoaded, setFlatsLoaded] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  
  const [isAdding, setIsAdding] = useState(false);
  const [newInvite, setNewInvite] = useState({ email: '', targetRole: 'RESIDENT', flatId: '' });
  const [generatedLink, setGeneratedLink] = useState('');

  const fetchData = async () => {
    try {
      const [invitesRes, flatsRes] = await Promise.all([
        api.get('/admin/invites'),
        api.get('/admin/flats')
      ]);
      setInvites(invitesRes.data);
      setFlats(flatsRes.data);
      setFlatsLoaded(true);
    } catch (err) {
      setError(apiMessage(err, 'Failed to load data.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
  }, []);

  const handleCreateInvite = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccess('');
    setGeneratedLink('');
    
    try {
      const payload: any = {
        email: newInvite.email,
        targetRole: newInvite.targetRole
      };
      
      if (newInvite.targetRole === 'RESIDENT') {
        if (!newInvite.flatId) {
          setError('Flat selection is required for Resident invites.');
          return;
        }
        payload.flatId = newInvite.flatId;
      }

      const response = await api.post('/admin/invites', payload);
      
      const baseUrl = window.location.origin;
      const link = `${baseUrl}${response.data.inviteUrl}`;
      setGeneratedLink(link);
      setSuccess('Invite created successfully!');
      
      // Reset form but keep the link visible
      setNewInvite({ email: '', targetRole: 'RESIDENT', flatId: '' });
      fetchData();
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to create invite.');
    }
  };

  const handleRevoke = async (id: string) => {
    if (!window.confirm('Are you sure you want to revoke this invite?')) return;
    
    try {
      await api.delete(`/admin/invites/${id}`);
      setSuccess('Invite revoked.');
      fetchData();
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to revoke invite.');
    }
  };

  const copyToClipboard = async () => {
    try {
      await navigator.clipboard.writeText(generatedLink);
      setError('');
      setSuccess('Link copied.');
    } catch {
      setSuccess('');
      setError('Could not copy the link. Select it and copy it yourself.');
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader
        eyebrow="People · Admin"
        title="Invites"
        subtitle="Send registration links to residents and staff. An invite only works for the email it was sent to."
        actions={<Button onClick={() => { setIsAdding(!isAdding); setGeneratedLink(''); }}>{isAdding ? 'Cancel' : 'Create invite'}</Button>}
      />
    <div className="card al-enter p-5 sm:p-6">

      {error && <div className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">{error}</div>}
      {success && <div className="mb-4 p-3 text-sm bg-[var(--color-action-soft)] text-[var(--color-forest)] border border-[#B3D4C2] rounded-[var(--radius-input)]">{success}</div>}

      {isAdding && (
        <div className="mb-8 p-5 bg-[var(--color-neutral-50)] rounded-lg border border-[var(--color-neutral-200)]">
          <h3 className="font-semibold text-lg mb-4">Create New Invite</h3>
          
          <form onSubmit={handleCreateInvite} className="space-y-4 mb-4">
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <Input 
                label="Email Address *" 
                type="email"
                placeholder="user@example.com" 
                value={newInvite.email} 
                onChange={(e) => setNewInvite({...newInvite, email: e.target.value})}
                required
              />
              <div>
                <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Role *</label>
                <select 
                  className="w-full h-10 px-3 py-2 bg-white border border-[var(--color-neutral-300)] rounded-lg focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent transition-shadow sm:text-sm"
                  value={newInvite.targetRole}
                  onChange={(e) => setNewInvite({...newInvite, targetRole: e.target.value})}
                  required
                >
                  <option value="RESIDENT">Resident</option>
                  <option value="ADMIN">Admin</option>
                  <option value="ACCOUNTANT">Accountant</option>
                  <option value="AUDITOR">Auditor</option>
                </select>
              </div>
            </div>

            {newInvite.targetRole === 'RESIDENT' && (
              <div>
                <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Assign Flat *</label>
                <select 
                  className="w-full max-w-md h-10 px-3 py-2 bg-white border border-[var(--color-neutral-300)] rounded-lg focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent transition-shadow sm:text-sm"
                  value={newInvite.flatId}
                  onChange={(e) => setNewInvite({...newInvite, flatId: e.target.value})}
                  required
                >
                  <option value="">-- Select Flat --</option>
                  {flats.map(f => (
                    <option key={f.id} value={f.id}>{flatLabel(f)}</option>
                  ))}
                </select>
                {!loading && flatsLoaded && flats.length === 0 && (
                  <p className="text-red-500 text-xs mt-1">Please add flats in the Flat Management section first.</p>
                )}
              </div>
            )}
            
            <Button type="submit" disabled={newInvite.targetRole === 'RESIDENT' && flats.length === 0}>Generate Link</Button>
          </form>

          {generatedLink && (
            <div className="mt-4 p-4 bg-white border border-[var(--color-primary-200)] rounded-lg">
              <p className="text-sm font-medium text-[var(--color-primary-700)] mb-2">Invite Link Generated:</p>
              <div className="flex gap-2">
                <input 
                  type="text" 
                  readOnly 
                  value={generatedLink}
                  className="flex-1 px-3 py-2 bg-[var(--color-neutral-50)] border border-[var(--color-neutral-200)] rounded-lg text-sm text-[var(--color-neutral-700)]"
                />
                <Button onClick={copyToClipboard} variant="secondary">Copy</Button>
              </div>
              <p className="text-xs text-[var(--color-neutral-500)] mt-2">Share this link securely. It will expire in 7 days.</p>
            </div>
          )}
        </div>
      )}

      {loading ? (
        <div className="text-center py-8">Loading invites...</div>
      ) : invites.length === 0 ? (
        <div className="text-center py-8 text-[var(--color-neutral-500)] bg-[var(--color-neutral-50)] rounded-lg border border-dashed border-[var(--color-neutral-300)]">
          No invites sent yet.
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-[var(--color-neutral-200)] text-[var(--color-neutral-500)] font-mono text-[11px] uppercase tracking-wider">
                <th className="py-3 px-4 font-medium">Email</th>
                <th className="py-3 px-4 font-medium">Role</th>
                <th className="py-3 px-4 font-medium">Flat</th>
                <th className="py-3 px-4 font-medium">Status</th>
                <th className="py-3 px-4 font-medium text-right">Actions</th>
              </tr>
            </thead>
            <tbody>
              {invites.map((inv) => (
                <tr key={inv.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-page)]/60 transition-colors">
                  <td className="py-3 px-4 text-sm">{inv.email}</td>
                  <td className="py-3 px-4 text-sm">
                    <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-medium bg-purple-100 text-purple-800">
                      {inv.targetRole}
                    </span>
                  </td>
                  <td className="py-3 px-4 text-sm">{inv.flatNumber || '-'}</td>
                  <td className="py-3 px-4 text-sm">
                    {inv.used ? (
                      <span className="text-[var(--color-action)] font-medium">Used</span>
                    ) : new Date(inv.expiresAt) < new Date() ? (
                      <span className="text-red-500 font-medium">Expired</span>
                    ) : (
                      <span className="text-amber-500 font-medium">Pending</span>
                    )}
                  </td>
                  <td className="py-3 px-4 text-right">
                    {!inv.used && new Date(inv.expiresAt) >= new Date() && (
                      <button 
                        onClick={() => handleRevoke(inv.id)}
                        className="text-[var(--color-danger)] hover:text-[var(--color-overdue)] text-sm font-medium"
                      >
                        Revoke
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
    </div>
  );
};
