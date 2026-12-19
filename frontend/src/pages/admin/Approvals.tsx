import React, { useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Loading, Panel, Pill, ReasonDialog, Table, Td, Th } from '../../components/ui/Kit';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';

/**
 * FT5: people who registered from far away (or without a location) wait here until an admin
 * approves or rejects them. The rejected person gets the reason by email.
 */

interface Pending {
  type: string; // RESIDENT or ADMIN
  id: string;
  fullName: string;
  email: string;
  mobile?: string | null;
  role?: string | null;
  aptCode?: string | null;
  registeredAt?: string | null;
  distanceM?: number | null;
  accuracyM?: number | null;
}

const locationText = (distanceM?: number | null, accuracyM?: number | null) => {
  if (distanceM == null && accuracyM == null) return 'No location was sent';
  const parts: string[] = [];
  if (distanceM != null) parts.push(distanceM >= 1000 ? `${(distanceM / 1000).toFixed(1)} km from the society` : `${distanceM} m from the society`);
  parts.push(accuracyM == null ? 'accuracy unknown' : `accuracy ±${accuracyM} m`);
  return parts.join(', ');
};

const pathType = (p: Pending) => (p.type.toUpperCase() === 'RESIDENT' ? 'resident' : 'admin');

export const Approvals: React.FC = () => {
  const list = useLoad(async () => (await api.get<Pending[]>('/admin/approvals')).data);
  const [busy, setBusy] = useState('');
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [rejecting, setRejecting] = useState<Pending | null>(null);

  const approve = async (p: Pending) => {
    setBusy(p.id);
    setMsg(null);
    try {
      await api.post(`/admin/approvals/${pathType(p)}/${p.id}/approve`);
      setMsg({ kind: 'success', text: `${p.fullName} approved. They can sign in now.` });
      await list.reload();
    } catch (e) {
      setMsg({ kind: 'error', text: apiMessage(e, 'Could not approve.') });
    } finally {
      setBusy('');
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="People · Admin" title="Approvals" subtitle="New registrations that need a check before they can sign in." />
    <Panel title="Waiting for approval">
      <p className="text-sm text-[var(--color-neutral-600)]">
        These people registered from far from the society, or their phone sent no location. Check you know them before approving.
      </p>
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>Nobody is waiting.</Empty> : (
        <Table head={<><Th>Name</Th><Th>Type</Th><Th>Flat</Th><Th>Contact</Th><Th>Where they registered</Th><Th>When</Th><Th /></>}>
          {list.data.map((p) => (
            <tr key={`${p.type}-${p.id}`}>
              <Td className="font-medium">{p.fullName}</Td>
              <Td><Pill tone={p.type.toUpperCase() === 'RESIDENT' ? 'grey' : 'blue'}>{p.type.toUpperCase() === 'RESIDENT' ? 'Resident' : (p.role ?? 'Admin').toLowerCase().replace('_', ' ')}</Pill></Td>
              <Td>{p.aptCode ?? '-'}</Td>
              <Td><div>{p.email}</div>{p.mobile && <div className="text-xs text-[var(--color-neutral-500)]">{p.mobile}</div>}</Td>
              <Td>{locationText(p.distanceM, p.accuracyM)}</Td>
              <Td>{p.registeredAt ? new Date(p.registeredAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '-'}</Td>
              <Td right>
                <div className="flex gap-2 justify-end">
                  <Button size="sm" isLoading={busy === p.id} onClick={() => approve(p)}>Approve</Button>
                  <Button size="sm" variant="danger" disabled={!!busy} onClick={() => setRejecting(p)}>Reject</Button>
                </div>
              </Td>
            </tr>
          ))}
        </Table>
      )}
      <ReasonDialog
        open={!!rejecting}
        title={`Reject ${rejecting?.fullName ?? ''}`}
        label="Reason (they will see it in their email)"
        confirmText="Reject"
        danger
        onClose={() => setRejecting(null)}
        onConfirm={async (reason) => {
          if (reason.length > 500) throw new Error('Keep the reason under 500 characters.');
          const p = rejecting!;
          await orThrowMessage(api.post(`/admin/approvals/${pathType(p)}/${p.id}/reject`, { reason }));
          setMsg({ kind: 'success', text: `${p.fullName} rejected.` });
          await list.reload();
        }}
      />
    </Panel>
    </div>
  );
};
