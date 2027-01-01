import { useMemo } from 'react';
import api from '../services/api';
import { useLoad } from './useLoad';
import { useAuth } from '../contexts/AuthContext';
import { canManageCommunity } from '../services/permissions';

export interface FlatOption {
  id: string;
  code: string;
  block: string;
}

/**
 * Flats to pick from in admin forms. GET /admin/flats is for admins only, so accountants and
 * auditors fall back to the flats that appear on bills.
 */
export const useFlatOptions = () => {
  const { role } = useAuth();
  const admin = canManageCommunity(role);
  const load = useLoad(async () => {
    const [flats, bills] = await Promise.all([
      admin
        ? api.get<{ id: string; flatNumber: string; block?: string | null }[]>('/admin/flats').then((r) => r.data).catch(() => [])
        : [],
      api.get<{ flatId: string; aptCode?: string }[]>('/admin/accounting/bills/flats').then((r) => r.data).catch(() => []),
    ]);
    const byId = new Map<string, FlatOption>();
    for (const f of flats) byId.set(f.id, { id: f.id, code: `${f.block ? `${f.block}-` : ''}${f.flatNumber}`, block: f.block ?? '' });
    for (const b of bills) {
      if (!byId.has(b.flatId)) {
        const code = b.aptCode ?? b.flatId.slice(0, 8);
        byId.set(b.flatId, { id: b.flatId, code, block: code.includes('-') ? code.split('-')[0] : '' });
      }
    }
    return [...byId.values()].sort((a, b) => a.code.localeCompare(b.code, 'en', { numeric: true }));
  }, [admin]);
  const flats = useMemo(() => load.data ?? [], [load.data]);
  const codeOf = useMemo(() => {
    const m = new Map(flats.map((f) => [f.id, f.code]));
    return (id?: string | null) => (id ? m.get(id) ?? id.slice(0, 8) : '-');
  }, [flats]);
  return { flats, codeOf, loading: load.loading };
};
