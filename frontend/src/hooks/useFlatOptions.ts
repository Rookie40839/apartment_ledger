import { useMemo } from 'react';
import api from '../services/api';
import { toFlatOptions, type FlatOptionDto } from '../services/flatOptions';
import { useLoad } from './useLoad';

/** Every flat of the society, to pick from in accounting forms. Show <FlatsNotice> with it, so an empty list says why. */
export const useFlatOptions = () => {
  const load = useLoad(async () => toFlatOptions((await api.get<FlatOptionDto[]>('/admin/accounting/flats')).data));
  const flats = useMemo(() => load.data ?? [], [load.data]);
  return { flats, loading: load.loading, error: load.error, loaded: load.data !== null, reload: load.reload };
};
