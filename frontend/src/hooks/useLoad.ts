import { useCallback, useEffect, useRef, useState } from 'react';
import { apiMessage } from '../services/errors';

/** Loads data once (and again on `reload`), keeping the user-facing error text. */
export const useLoad = <T,>(load: () => Promise<T>, deps: readonly unknown[] = []) => {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const loadRef = useRef(load);
  useEffect(() => {
    loadRef.current = load;
  });

  const reload = useCallback(async () => {
    setLoading(true);
    try {
      setData(await loadRef.current());
      setError('');
    } catch (e) {
      setError(apiMessage(e, 'Could not load this page.'));
    } finally {
      setLoading(false);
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
