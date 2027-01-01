import React, { useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Loading, Panel, ReasonDialog, Table, Td, Th } from '../../components/ui/Kit';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import type { components } from '../../api/types';
import { apiMessage } from '../../services/errors';

/** FT5: new societies wait for the platform team (PLATFORM_ADMIN) before their admin can sign in. */

type PendingSociety = components['schemas']['PendingSociety'];

interface DemoRequest {
  id: string;
  name: string;
  mobile: string;
  societyName: string;
  city: string;
  flatCount: number;
  createdAt: string;
}

/** Everyone who asked for a demo on the website, newest first. */
const DemoRequests: React.FC = () => {
  const list = useLoad(async () => (await api.get<DemoRequest[]>('/platform/demo-requests')).data);
  return (
    <Panel title="Demo requests from the website">
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No demo requests yet.</Empty> : (
        <Table head={<><Th>Name</Th><Th>Mobile</Th><Th>Society</Th><Th>City</Th><Th right>Flats</Th><Th>Asked on</Th></>}>
          {list.data.map((r) => (
            <tr key={r.id}>
              <Td className="font-medium">{r.name}</Td>
              <Td><a className="text-[var(--color-primary-600)] hover:underline" href={`tel:${r.mobile}`}>{r.mobile}</a></Td>
              <Td>{r.societyName}</Td>
              <Td>{r.city}</Td>
              <Td right>{r.flatCount}</Td>
              <Td>{new Date(r.createdAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })}</Td>
            </tr>
          ))}
        </Table>
      )}
    </Panel>
  );
};

export const PlatformSocieties: React.FC = () => {
  const list = useLoad(async () => (await api.get<PendingSociety[]>('/platform/societies/pending')).data);
  const [busy, setBusy] = useState('');
  const [msg, setMsg] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);
  const [rejecting, setRejecting] = useState<PendingSociety | null>(null);

  const approve = async (s: PendingSociety) => {
    setBusy(s.id!);
    setMsg(null);
    try {
      await api.post(`/platform/societies/${s.id}/approve`);
      setMsg({ kind: 'success', text: `${s.name} approved. Its admin can sign in now.` });
      await list.reload();
    } catch (e) {
      setMsg({ kind: 'error', text: apiMessage(e, 'Could not approve the society.') });
    } finally {
      setBusy('');
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Platform" title="New societies" subtitle="Visible to the platform team only." />
    <Panel title="Societies waiting for approval">
      <p className="text-sm text-[var(--color-neutral-600)]">Visible to the platform team only. Approving lets the society's first admin sign in.</p>
      {msg && <Alert kind={msg.kind}>{msg.text}</Alert>}
      {list.loading ? <Loading /> : list.error ? <Alert>{list.error}</Alert> : !list.data?.length ? <Empty>No society is waiting.</Empty> : (
        <Table head={<><Th>Society</Th><Th>Address</Th><Th right>Flats</Th><Th>Admin</Th><Th>Location</Th><Th>Registered</Th><Th /></>}>
          {list.data.map((s) => (
            <tr key={s.id}>
              <Td className="font-medium">{s.name}</Td>
              <Td>{[s.addressStreet, s.addressCity, s.addressState, s.addressPin].filter(Boolean).join(', ')}</Td>
              <Td right>{s.flatCountApprox ?? '-'}</Td>
              <Td><div>{s.adminName}</div><div className="text-xs text-[var(--color-neutral-500)]">{s.adminEmail}{s.adminMobile ? ` · ${s.adminMobile}` : ''}</div></Td>
              <Td>
                {s.lat != null && s.lng != null ? (
                  <a className="text-[var(--color-primary-600)] hover:underline" href={`https://www.openstreetmap.org/?mlat=${s.lat}&mlon=${s.lng}#map=17/${s.lat}/${s.lng}`} target="_blank" rel="noopener noreferrer">
                    Map{s.locationAccuracyM != null ? ` (±${s.locationAccuracyM} m)` : ''}
                  </a>
                ) : 'No location'}
              </Td>
              <Td>{s.registeredAt ? new Date(s.registeredAt).toLocaleDateString('en-IN') : '-'}</Td>
              <Td right>
                <div className="flex gap-2 justify-end">
                  <Button size="sm" isLoading={busy === s.id} onClick={() => approve(s)}>Approve</Button>
                  <Button size="sm" variant="danger" disabled={!!busy} onClick={() => setRejecting(s)}>Reject</Button>
                </div>
              </Td>
            </tr>
          ))}
        </Table>
      )}
      <ReasonDialog
        open={!!rejecting}
        title={`Reject ${rejecting?.name ?? ''}`}
        label="Reason (the admin will see it in their email)"
        confirmText="Reject society"
        danger
        onClose={() => setRejecting(null)}
        onConfirm={async (reason) => {
          if (reason.length > 500) throw new Error('Keep the reason under 500 characters.');
          await orThrowMessage(api.post(`/platform/societies/${rejecting!.id}/reject`, { reason }));
          setMsg({ kind: 'success', text: `${rejecting!.name} rejected.` });
          await list.reload();
        }}
      />
    </Panel>
    <DemoRequests />
    </div>
  );
};
