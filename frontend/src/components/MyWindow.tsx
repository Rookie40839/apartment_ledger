import React from 'react';

/**
 * A resident's own flat in the building: lit when nothing is owed. Every other window looks the same
 * on purpose, because residents must not see which neighbours have paid.
 */
export const MyWindow: React.FC<{ label?: string | null; paid: boolean }> = ({ label, paid }) => (
  <div className="w-full max-w-[230px]" role="img" aria-label={`${label ? `Flat ${label}` : 'Your flat'}: ${paid ? 'the light is on, nothing is due' : 'the light is off until you pay'}`}>
    <div className="grid grid-cols-6 gap-2 rounded-t-[8px] bg-[var(--lw-wall)] p-3">
      {Array.from({ length: 24 }, (_, i) => (
        <span key={i} className={`lw-window h-6 rounded-[2px] ${i === 9 ? `outline-2 outline-offset-2 outline-white ${paid ? 'lw-on' : ''}` : ''}`} />
      ))}
    </div>
    <div className="h-1.5 bg-[var(--lw-ledge)]" />
  </div>
);
