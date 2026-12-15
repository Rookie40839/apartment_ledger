import React, { useEffect, useState } from 'react';

/** Copies `value` (a UPI ID, an account number, a UTR) and says whether it worked. */
export const CopyButton: React.FC<{ value: string; label: string }> = ({ value, label }) => {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle');
  useEffect(() => {
    if (state === 'idle') return;
    const t = setTimeout(() => setState('idle'), 2000);
    return () => clearTimeout(t);
  }, [state]);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      setState('copied');
    } catch {
      setState('failed'); // no permission, or not a secure page: the text can still be selected
    }
  };

  return (
    <button
      type="button"
      onClick={copy}
      aria-label={`Copy ${label}`}
      className="shrink-0 px-2 py-1 text-xs font-semibold text-[var(--color-forest)] border border-[var(--color-border)] rounded-md hover:bg-[var(--color-action-soft)]"
    >
      <span aria-live="polite">{state === 'copied' ? 'Copied' : state === 'failed' ? 'Select and copy' : 'Copy'}</span>
    </button>
  );
};
