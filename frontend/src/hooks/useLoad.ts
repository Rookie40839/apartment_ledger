import { useCallback, useEffect, useRef, useState } from 'react';
import { apiMessage } from '../services/errors';

/** Loads data once (and again on `reload`), keeping the user-facing error text. The latest load wins if several overlap. */
export const useLoad = <T,>(load: () => Promise<T>, deps: readonly unknown[] = []) => {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const latest = useRef(0);
  const loadRef = useRef(load);
  useEffect(() => {
    loadRef.current = load;
  });

  const reload = useCallback(async () => {
    const mine = ++latest.current;
    setLoading(true);
    try {
      const loaded = await loadRef.current();
      if (mine !== latest.current) return;
      setData(loaded);
      setError('');
    } catch (e) {
      if (mine === latest.current) setError(apiMessage(e, 'Could not load this page.'));
    } finally {
      if (mine === latest.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    reload();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);

  return { data, error, loading, reload, setData };
};

/** Runs an action and turns a failure into an Error with a user-facing message (for ReasonDialog). */
export const orThrowMessage = async <T,>(p: Promise<T>, fallback = 'That did not work. Please try again.'): Promise<T> => {
  try {
    return await p;
  } catch (e) {
    throw new Error(apiMessage(e, fallback));
  }
};
