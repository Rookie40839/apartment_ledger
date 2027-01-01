import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { ChevronRight } from 'lucide-react';
import { STATE_LABEL, buildings, type FlatLight } from '../services/building';

const LOOK: Record<FlatLight['state'], string> = {
  PAID: 'lw-on',
  DUE: 'lw-due',
  BEHIND: 'lw-behind',
  NO_BILL: 'lw-nobill',
};

/** Staff only: a window for every flat, lit once it has paid. Arrow keys move between windows. */
export const FlatBuilding: React.FC<{ flats: FlatLight[] }> = ({ flats }) => {
  const all = buildings(flats);
  const [at, setAt] = useState(0);
  const [picked, setPicked] = useState<string | null>(null);
  const building = all[Math.min(at, all.length - 1)];
  if (!building) return null;

  const list = building.rows.flat();
  const shown = list.find((f) => f.flatId === picked);
  const compact = building.rows.length > 10;

  const move = (e: React.KeyboardEvent<HTMLDivElement>) => {
    const step = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: building.cols, ArrowUp: -building.cols }[e.key];
    if (!step) return;
    e.preventDefault();
    const windows = [...e.currentTarget.querySelectorAll<HTMLButtonElement>('button')];
    windows[windows.indexOf(document.activeElement as HTMLButtonElement) + step]?.focus();
  };

  return (
    <div className="min-w-0">
      {all.length > 1 && (
        <div className="mb-3 flex gap-2 overflow-x-auto p-1 -m-1" role="group" aria-label="Block">
          {all.map((b, i) => (
            <button key={b.block} type="button" aria-pressed={b === building} onClick={() => { setAt(i); setPicked(null); }}
              className={`shrink-0 h-9 px-3.5 rounded-full text-[13px] font-semibold transition-colors ${b === building ? 'bg-[var(--lw-lit)] text-[var(--color-ink)]' : 'bg-[var(--lw-wall)] text-[#D3E0D9] hover:text-white'}`}>
              {b.block || 'Other flats'} <span className="tnum font-medium">{b.paid}/{b.rows.flat().length}</span>
            </button>
          ))}
        </div>
      )}
      <div className="mx-auto max-h-[340px] overflow-y-auto rounded-t-[10px] bg-[var(--lw-wall)] p-3.5 sm:p-4" style={{ maxWidth: building.cols * 68 + 32 }}>
        <div role="group" aria-label={`Flats${building.block ? ` in block ${building.block}` : ''}`} onKeyDown={move}
          className={`grid ${compact ? 'gap-1.5' : 'gap-2'}`}>
          {building.rows.map((row) => (
            <div key={row[0].flatId} className={`grid ${compact ? 'gap-1.5' : 'gap-2'}`} style={{ gridTemplateColumns: `repeat(${building.cols}, minmax(0, 1fr))` }}>
              {row.map((f) => (
                <button key={f.flatId} type="button" tabIndex={f === (shown ?? list[0]) ? 0 : -1}
                  aria-label={`${f.label}, ${STATE_LABEL[f.state]}`} title={`${f.label}, ${STATE_LABEL[f.state]}`}
                  onClick={() => setPicked(f.flatId)} onFocus={() => setPicked(f.flatId)}
                  className={`lw-window rounded-[3px] ${compact ? 'h-[22px]' : 'h-[30px]'} ${LOOK[f.state]} ${picked === f.flatId ? 'lw-picked' : ''}`} />
              ))}
            </div>
          ))}
        </div>
      </div>
      <div className="h-2 bg-[var(--lw-ledge)]" />
      <div className="mt-3 flex min-h-6 flex-wrap items-center gap-x-4 gap-y-1.5 text-[13px] text-[#C4D3CB]">
        {shown ? (
          <>
            <span className="font-semibold text-white" aria-live="polite">{shown.label}, {STATE_LABEL[shown.state]}</span>
            {shown.aptCode && (
              <Link to={`/admin/billing/manage?q=${encodeURIComponent(shown.aptCode)}`} className="inline-flex items-center gap-0.5 font-semibold text-[var(--lw-lit)] hover:underline">
                See its bills <ChevronRight size={14} />
              </Link>
            )}
          </>
        ) : (
          ([['PAID', 'Paid'], ['DUE', 'Due'], ['BEHIND', 'Behind'], ['NO_BILL', 'No bill']] as const).map(([state, label]) => (
            <span key={state} className="inline-flex items-center gap-1.5"><span className={`lw-window h-3.5 w-3.5 rounded-[2px] ${LOOK[state]}`} /> {label}</span>
          ))
        )}
      </div>
    </div>
  );
};
