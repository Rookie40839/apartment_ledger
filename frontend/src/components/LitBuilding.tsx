import React, { useEffect, useRef, useState } from 'react';
import { reducedMotion } from '../hooks/useCountUp';
import { FLATS, PAID, litFlats } from '../services/litFlats';

/**
 * The landing page's picture: one window per flat, lighting up as flats pay. It starts when it
 * scrolls into view and stops at PAID. With reduced motion it is simply shown finished.
 */
export const LitBuilding: React.FC = () => {
  const [paid, setPaid] = useState(() => (reducedMotion() ? PAID : 9));
  const [picked, setPicked] = useState<number | null>(null);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el || reducedMotion()) return;
    let timer: ReturnType<typeof setInterval> | undefined;
    const seen = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) return;
      seen.disconnect();
      timer = setInterval(() => setPaid((n) => Math.min(PAID, n + 1)), 130);
    }, { threshold: 0.2 });
    seen.observe(el);
    return () => {
      seen.disconnect();
      clearInterval(timer);
    };
  }, []);

  const flats = litFlats(paid);
  const shown = picked === null ? null : flats[picked];

  return (
    <div ref={ref} className="w-full max-w-[560px] lg:justify-self-end">
      <div className="flex items-end justify-between gap-4 px-1 pb-4" aria-hidden="true">
        <div>
          <p className="text-[15px] text-[#C4D3CB]">Sample society, December</p>
          <p className="text-[23px] sm:text-[30px] font-bold tracking-tight whitespace-nowrap tnum">{paid} of {FLATS} flats paid</p>
        </div>
        <p className="min-w-24 text-right text-sm text-[var(--lw-lit)]">
          {shown ? `${shown.name}, ${shown.lit ? 'paid' : 'not paid yet'}` : 'Tap a window'}
        </p>
      </div>
      <div role="img" aria-label={`A building where each window is a flat. ${PAID} of ${FLATS} are lit because they have paid.`}
        className="rounded-t-[10px] bg-[var(--lw-wall)] px-4 pt-4 sm:px-6 sm:pt-6">
        <div className="grid grid-cols-8 gap-2 sm:gap-3">
          {flats.map((f, i) => (
            <span
              key={f.name}
              onClick={() => setPicked(i)}
              onMouseEnter={() => setPicked(i)}
              className={`lw-window h-[38px] sm:h-[46px] rounded-[3px] ${f.lit ? 'lw-on' : ''} ${picked === i ? 'lw-picked' : ''}`}
            />
          ))}
        </div>
        <div className="mx-auto mt-6 h-[58px] w-[92px] rounded-t-md border-[3px] border-b-0 border-[var(--lw-ledge)] bg-[var(--lw-night)]" />
      </div>
    </div>
  );
};
