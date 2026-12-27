import React, { useState, useEffect } from 'react';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { flatLabel } from '../../services/format';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { FlatAmounts } from '../../components/FlatAmounts';
import { Plus, X } from 'lucide-react';
import { AptTag, PageHeader, SearchField, Segmented, StatTile, Surface } from '../../components/ui/Design';
import { Alert, Empty, Pill, Table, Td, Th } from '../../components/ui/Kit';
import { CountUp, Entrance } from '../../components/ui/motion';

/** People who have left stay on the flat's list, but no longer live there. */
const livingIn = (f: { residents?: { status: string }[] }) => (f.residents ?? []).filter((r) => r.status === 'ACTIVE').length;

const tileTone = (status: string) =>
  status === 'VACANT'
    ? 'bg-[var(--color-page)] text-[var(--color-text-muted)] border-dashed border-[var(--color-neutral-300)]'
    : status === 'PARTIAL' || status === 'PARTIALLY_OCCUPIED'
      ? 'bg-[var(--color-warning-soft)] text-[#6B5A1E] border-[var(--color-warning)]'
      : 'bg-[var(--color-action-soft)] text-[var(--color-forest)] border-[#B3D4C2]';

interface FlatResident {
  id: string;
  fullName: string;
  email: string;
  aptCode: string;
  ownershipType: string;
  status: string;
}

interface Flat {
  id: string;
  flatNumber: string;
  block: string;
  floor: number;
  status: string;
  createdAt: string;
  residents: FlatResident[];
}

export const FlatManagement: React.FC = () => {
  const [flats, setFlats] = useState<Flat[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  
  const [isAdding, setIsAdding] = useState(false);
  const [newFlat, setNewFlat] = useState({ flatNumber: '', block: '', floor: '' });

  const [amountsOf, setAmountsOf] = useState<{ id: string; code: string } | null>(null);
  const [view, setView] = useState<'flats' | 'residents'>('flats');
  const [picked, setPicked] = useState<Flat | null>(null);
  const [query, setQuery] = useState('');

  const fetchFlats = async () => {
    try {
      const response = await api.get('/admin/flats');
      setFlats(response.data);
      setPicked((p) => (p ? response.data.find((f: Flat) => f.id === p.id) ?? null : null));
    } catch (err) {
      setError(apiMessage(err, 'Failed to load flats.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchFlats();
  }, []);

  const handleAddFlat = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccess('');
    
    try {
      await api.post('/admin/flats', {
        flatNumber: newFlat.flatNumber,
        block: newFlat.block || undefined,
        floor: newFlat.floor ? parseInt(newFlat.floor) : undefined
      });
      setSuccess('Flat added successfully!');
      setIsAdding(false);
      setNewFlat({ flatNumber: '', block: '', floor: '' });
      fetchFlats();
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to add flat.');
    }
  };

  const deactivate = async (flat: Flat, r: FlatResident) => {
    if (!window.confirm(`Deactivate ${r.fullName}? They will be signed out and can't sign in again. The flat's bills and payments stay.`)) return;
    setError('');
    setSuccess('');
    try {
      await api.put(`/admin/flats/${flat.id}/residents/${r.id}/deactivate`);
      setSuccess(`${r.fullName} was deactivated.`);
      await fetchFlats();
    } catch (err) {
      setError(apiMessage(err, 'Could not deactivate the resident.'));
    }
  };

  const occupied = flats.filter((f) => f.residents?.length && f.status !== 'VACANT').length;
  const vacant = flats.filter((f) => f.status === 'VACANT' || !f.residents?.length).length;
  const blocks = [...new Set(flats.map((f) => f.block || 'Other'))].sort();
  const residents = flats.flatMap((f) => (f.residents ?? []).map((r) => ({ ...r, flat: flatLabel(f) })));
  const q = query.trim().toLowerCase();
  const shownResidents = residents.filter((r) => !q || [r.fullName, r.aptCode, r.flat, r.email].some((x) => (x ?? '').toLowerCase().includes(q)));

  return (
    <div className="space-y-5">
      <PageHeader
        eyebrow="People · Admin"
        title="Flats & residents"
        subtitle="Flat registry and resident profiles. Search by apartment code."
        actions={<Button onClick={() => setIsAdding(!isAdding)}>{isAdding ? <><X size={17} /> Cancel</> : <><Plus size={17} /> Add flat</>}</Button>}
      />

      {error && <Alert>{error}</Alert>}
      {success && <Alert kind="success">{success}</Alert>}

      {amountsOf && <FlatAmounts key={amountsOf.id} flat={amountsOf} onClose={() => setAmountsOf(null)} />}

      {isAdding && (
        <Surface>
          <form onSubmit={handleAddFlat}>
            <h3 className="text-[16px] font-bold mb-4">New flat</h3>
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4 mb-4">
              <Input label="Flat number *" placeholder="e.g. 101, A-101" value={newFlat.flatNumber} onChange={(e) => setNewFlat({ ...newFlat, flatNumber: e.target.value })} required />
              <Input label="Block / building" placeholder="e.g. A, B, Tower 1" value={newFlat.block} onChange={(e) => setNewFlat({ ...newFlat, block: e.target.value })} />
              <Input label="Floor" type="number" placeholder="e.g. 1" value={newFlat.floor} onChange={(e) => setNewFlat({ ...newFlat, floor: e.target.value })} />
            </div>
            <Button type="submit">Save flat</Button>
          </form>
        </Surface>
      )}

      <Segmented value={view} onChange={setView} options={[['flats', 'Flats'], ['residents', 'Residents']]} className="w-full sm:w-fit sm:min-w-[320px]" />

      {loading ? (
        <Empty>Loading flats...</Empty>
      ) : flats.length === 0 ? (
        <Surface><Empty>No flats added yet. Click "Add flat" to get started.</Empty></Surface>
      ) : view === 'flats' ? (
        <>
          <div className="grid grid-cols-3 gap-3">
            <StatTile i={1} label="Occupied" value={<CountUp value={occupied} />} />
            <StatTile i={2} label="Vacant" value={<CountUp value={vacant} />} />
            <StatTile i={3} label="Total flats" value={<CountUp value={flats.length} />} />
          </div>
          <div className="flex flex-wrap gap-4 text-xs text-[var(--color-text-muted)]">
            <span className="inline-flex items-center gap-1.5"><span className="w-3 h-3 rounded bg-[var(--color-action-soft)] border border-[#B3D4C2]" /> Occupied</span>
            <span className="inline-flex items-center gap-1.5"><span className="w-3 h-3 rounded bg-[var(--color-warning-soft)] border border-[var(--color-warning)]" /> Partly occupied</span>
            <span className="inline-flex items-center gap-1.5"><span className="w-3 h-3 rounded bg-[var(--color-page)] border border-dashed border-[var(--color-neutral-300)]" /> Vacant</span>
          </div>
          <div className="grid gap-4 xl:grid-cols-2">
            {blocks.map((b, bi) => {
              const inBlock = flats.filter((f) => (f.block || 'Other') === b).sort((x, y) => (x.floor ?? 0) - (y.floor ?? 0) || x.flatNumber.localeCompare(y.flatNumber));
              return (
                <Surface key={b} i={4 + bi}>
                  <div className="flex items-center justify-between mb-3">
                    <h3 className="text-[16px] font-bold">{b === 'Other' ? 'No block' : `Block ${b}`}</h3>
                    <span className="mono text-xs text-[var(--color-text-muted)]">{inBlock.length} flats</span>
                  </div>
                  <div className="grid grid-cols-4 sm:grid-cols-6 gap-2">
                    {inBlock.map((f) => (
                      <button
                        key={f.id}
                        type="button"
                        onClick={() => setPicked(f)}
                        title={f.residents?.map((r) => r.fullName).join(', ') || 'Vacant'}
                        className={`h-14 rounded-[10px] border text-center transition-transform hover:-translate-y-0.5 ${tileTone(f.residents?.length ? f.status : 'VACANT')} ${picked?.id === f.id ? 'ring-2 ring-[var(--color-ink)]' : ''}`}
                      >
                        <span className="block mono text-[12px] font-medium">{flatLabel(f)}</span>
                        <span className="block text-[10.5px] opacity-80">{livingIn(f) ? `${livingIn(f)} res.` : 'Vacant'}</span>
                      </button>
                    ))}
                  </div>
                </Surface>
              );
            })}
          </div>
          {picked && (
            <Entrance className="card p-5">
              <div className="flex flex-wrap items-center justify-between gap-3 mb-3">
                <div>
                  <p className="eyebrow">Flat{picked.floor != null ? ` · floor ${picked.floor}` : ''}</p>
                  <h3 className="text-[20px] font-bold mono">{flatLabel(picked)}</h3>
                </div>
                <div className="flex gap-2">
                  <Button size="sm" variant="secondary" onClick={() => setAmountsOf({ id: picked.id, code: flatLabel(picked) })}>Monthly amount</Button>
                  <Button size="sm" variant="ghost" onClick={() => setPicked(null)} aria-label="Close"><X size={16} /></Button>
                </div>
              </div>
              {picked.residents?.length ? (
                <ul className="divide-y divide-[var(--color-border)]">
                  {picked.residents.map((r) => (
                    <li key={r.id} className="py-2.5 flex flex-wrap items-center gap-3 text-sm">
                      <span className="font-semibold">{r.fullName}</span>
                      <AptTag code={r.aptCode} />
                      <span className="text-[var(--color-text-muted)]">{r.ownershipType}</span>
                      <span className="text-[var(--color-text-muted)]">{r.email}</span>
                      {r.status === 'ACTIVE'
                        ? <Button size="sm" variant="ghost" className="ml-auto" onClick={() => deactivate(picked, r)}>Deactivate</Button>
                        : <span className="ml-auto"><Pill tone="grey">{(r.status ?? '').charAt(0) + (r.status ?? '').slice(1).toLowerCase().replace(/_/g, ' ')}</Pill></span>}
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="text-sm text-[var(--color-text-muted)]">No resident mapped to this flat.</p>
              )}
            </Entrance>
          )}
        </>
      ) : (
        <>
          <SearchField placeholder="Search name, apartment code or flat" value={query} onChange={(e) => setQuery(e.target.value)} aria-label="Search residents" />
          <Surface padded={false} i={1}>
            {shownResidents.length === 0 ? <Empty>No residents match.</Empty> : (
              <div className="px-4">
                <Table head={<><Th>Apt code</Th><Th>Name</Th><Th>Flat</Th><Th>Type</Th><Th>Email</Th><Th>Status</Th></>}>
                  {shownResidents.map((r) => (
                    <tr key={r.id}>
                      <Td><AptTag code={r.aptCode} /></Td>
                      <Td className="font-semibold">{r.fullName}</Td>
                      <Td className="mono text-xs">{r.flat}</Td>
                      <Td className="text-[var(--color-text-muted)]">{r.ownershipType}</Td>
                      <Td className="text-[var(--color-text-muted)]">{r.email}</Td>
                      <Td><Pill tone={r.status === 'ACTIVE' ? 'green' : 'grey'}>{(r.status ?? '').charAt(0) + (r.status ?? '').slice(1).toLowerCase()}</Pill></Td>
                    </tr>
                  ))}
                </Table>
              </div>
            )}
          </Surface>
        </>
      )}
    </div>
  );
};
