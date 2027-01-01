import { useEffect, useState } from 'react';

/** `value` once it has stopped changing for `ms`, so that typing a word asks the server once. */
export const useDebounced = <T,>(value: T, ms = 300): T => {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return settled;
};
