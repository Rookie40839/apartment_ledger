import React from 'react';
import { useCountUp } from '../../hooks/useCountUp';

/** Motion for the mockup redesign: numbers that count up, cards that rise in, bars that grow. */

/** A number that counts up to `value`, shown through `format` (whole numbers by default). */
export const CountUp: React.FC<{ value: number; format?: (n: number) => string; className?: string }> = ({
  value,
  format = (n) => Math.round(n).toLocaleString('en-IN'),
  className,
}) => {
  const v = useCountUp(value);
  return <span className={`tnum ${className ?? ''}`}>{format(v)}</span>;
};

/** Rises and fades in. `i` staggers siblings by 55 ms each. */
export const Entrance: React.FC<{ i?: number; className?: string; children: React.ReactNode; as?: 'div' | 'section' | 'li' }> = ({
  i = 0,
  className = '',
  children,
  as: Tag = 'div',
}) => (
  <Tag className={`al-enter ${className}`} style={{ ['--al-i' as string]: i } as React.CSSProperties}>
    {children}
  </Tag>
);

/** A progress bar (0..1) that grows from the left. */
export const AnimatedBar: React.FC<{ value: number; color?: string; track?: string; height?: number; i?: number }> = ({
  value,
  color = 'var(--color-action)',
  track = 'var(--color-neutral-100)',
  height = 6,
  i = 0,
}) => (
  <div className="w-full rounded-full overflow-hidden" style={{ background: track, height }}>
    <div
      className="al-bar h-full rounded-full"
      style={{ width: `${Math.max(0, Math.min(1, value)) * 100}%`, background: color, ['--al-i' as string]: i } as React.CSSProperties}
    />
  </div>
);
