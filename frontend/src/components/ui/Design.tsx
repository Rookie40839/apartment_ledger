import React from 'react';
import { Link } from 'react-router-dom';
import { ChevronRight, Search } from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import { AnimatedBar, Entrance } from './motion';

/**
 * Mockup redesign: the pieces every page shares, matching the 28-screen prototype
 * (and the Android app's lib/shared widgets).
 */

export type Tone = 'green' | 'red' | 'amber' | 'blue' | 'grey' | 'dark';

const toneTile: Record<Tone, string> = {
  green: 'bg-[var(--color-action-soft)] text-[var(--color-forest)]',
  red: 'bg-[var(--color-danger-soft)] text-[var(--color-danger)]',
  amber: 'bg-[var(--color-warning-soft)] text-[#8A6D1E]',
  blue: 'bg-[#E6EEF8] text-[#2D5B8C]',
  grey: 'bg-[var(--color-neutral-100)] text-[var(--color-neutral-600)]',
  dark: 'bg-[var(--color-ink)] text-white',
};

/** A rounded square with an icon in a soft tone. */
export const IconTile: React.FC<{ icon: LucideIcon; tone?: Tone; size?: number }> = ({ icon: Icon, tone = 'green', size = 40 }) => (
  <span
    className={`shrink-0 grid place-items-center rounded-[var(--radius-button)] ${toneTile[tone]}`}
    style={{ width: size, height: size }}
    aria-hidden="true"
  >
    <Icon size={Math.round(size * 0.48)} strokeWidth={1.9} />
  </span>
);

/** "Billing · Admin" above a bold title and a muted line. */
export const PageHeader: React.FC<{
  eyebrow?: string;
  title: React.ReactNode;
  subtitle?: React.ReactNode;
  actions?: React.ReactNode;
}> = ({ eyebrow, title, subtitle, actions }) => (
  <Entrance className="mb-5 flex flex-wrap items-end justify-between gap-4">
    <div className="min-w-0">
      {eyebrow && <p className="eyebrow mb-1.5">{eyebrow}</p>}
      <h1 className="text-[30px] sm:text-[34px] font-bold leading-[1.1] tracking-[-0.8px] text-[var(--color-text)]">{title}</h1>
      {subtitle && <p className="mt-1.5 text-[14px] sm:text-[15px] text-[var(--color-text-muted)] max-w-2xl">{subtitle}</p>}
    </div>
    {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
  </Entrance>
);

/** A section title with optional muted text or a link on the right. */
export const SectionHeader: React.FC<{ title: React.ReactNode; trailing?: React.ReactNode; action?: string; to?: string; onAction?: () => void; icon?: LucideIcon }> = ({
  title,
  trailing,
  action,
  to,
  onAction,
  icon: Icon,
}) => (
  <div className="flex items-center gap-3 mt-1 mb-3">
    <h2 className="flex-1 flex items-center gap-2 text-[16px] font-bold text-[var(--color-text)]">
      {Icon && <Icon size={17} strokeWidth={2} aria-hidden="true" />}
      {title}
    </h2>
    {trailing && <span className="text-xs mono text-[var(--color-text-muted)]">{trailing}</span>}
    {action && to && (
      <Link to={to} className="text-[13px] font-semibold text-[var(--color-action)] hover:underline">{action}</Link>
    )}
    {action && !to && onAction && (
      <button type="button" onClick={onAction} className="text-[13px] font-semibold text-[var(--color-action)] hover:underline">{action}</button>
    )}
  </div>
);

/** White card with the prototype's soft shadow. */
export const Surface: React.FC<{ className?: string; children: React.ReactNode; i?: number; padded?: boolean }> = ({ className = '', children, i, padded = true }) => {
  const inner = <div className={`card ${padded ? 'p-4 sm:p-5' : 'overflow-hidden'} ${className}`}>{children}</div>;
  return i === undefined ? inner : <Entrance i={i}>{inner}</Entrance>;
};

/** A small figure card: label, big value, caption, optional bar. */
export const StatTile: React.FC<{
  label: React.ReactNode;
  value: React.ReactNode;
  caption?: React.ReactNode;
  tone?: 'default' | 'red' | 'green' | 'amber';
  progress?: number;
  icon?: LucideIcon;
  i?: number;
  to?: string;
}> = ({ label, value, caption, tone = 'default', progress, icon, i = 0, to }) => {
  const color = { default: 'text-[var(--color-text)]', red: 'text-[var(--color-danger)]', green: 'text-[var(--color-action)]', amber: 'text-[#8A6D1E]' }[tone];
  const body = (
    <div className={`card h-full p-4 ${to ? 'card-hover' : ''}`}>
      <div className="flex items-start justify-between gap-2">
        <p className="text-[12.5px] font-medium text-[var(--color-text-muted)]">{label}</p>
        {icon && <IconTile icon={icon} size={30} tone={tone === 'red' ? 'red' : tone === 'amber' ? 'amber' : 'green'} />}
      </div>
      <p className={`mt-1 text-[24px] font-bold leading-tight tnum ${color}`}>{value}</p>
      {caption && <p className="mt-1 text-xs text-[var(--color-text-muted)]">{caption}</p>}
      {progress !== undefined && (
        <div className="mt-2">
          <AnimatedBar value={progress} height={5} i={i} color={tone === 'red' ? 'var(--color-danger)' : 'var(--color-action)'} />
        </div>
      )}
    </div>
  );
  return <Entrance i={i} className="h-full">{to ? <Link to={to} className="block h-full">{body}</Link> : body}</Entrance>;
};

/** The forest (or maroon, when overdue) card at the top of a home page. */
export const HeroCard: React.FC<{
  eyebrow: React.ReactNode;
  amount: React.ReactNode;
  trailing?: React.ReactNode;
  sub?: React.ReactNode;
  progress?: number;
  link?: { label: string; to: string };
  overdue?: boolean;
  children?: React.ReactNode;
  i?: number;
}> = ({ eyebrow, amount, trailing, sub, progress, link, overdue, children, i = 0 }) => {
  const [a, b] = overdue ? ['#6E2318', 'var(--color-overdue)'] : ['var(--color-forest)', 'var(--color-forest-dark)'];
  return (
    <Entrance i={i}>
      <div
        className="relative overflow-hidden rounded-[18px] p-5 sm:p-6 text-white"
        style={{ background: `linear-gradient(135deg, ${a}, ${b})`, boxShadow: overdue ? '0 8px 18px rgb(79 21 19 / 0.35)' : '0 8px 18px rgb(20 56 44 / 0.35)' }}
      >
        <span aria-hidden="true" className="absolute -right-[70px] -top-[40px] w-[230px] h-[230px] rounded-full border border-white/15" />
        <span
          aria-hidden="true"
          className="absolute -right-[26px] -bottom-[34px] w-[140px] h-[120px] rounded-[28px] -rotate-[20deg]"
          style={{ background: overdue ? 'linear-gradient(90deg, rgb(224 160 112 / 0.2), rgb(224 160 112 / 0.06))' : 'linear-gradient(90deg, rgb(217 194 122 / 0.18), rgb(217 194 122 / 0.04))' }}
        />
        <div className="relative">
          <p className="mono text-[11px] font-medium tracking-[1.4px] uppercase text-white/75">{eyebrow}</p>
          <p className="mt-2 flex items-baseline gap-2 flex-wrap">
            <span className="text-[36px] sm:text-[40px] font-bold leading-none tnum tracking-[0.5px]">{amount}</span>
            {trailing && <span className="text-sm text-white/75">{trailing}</span>}
          </p>
          {progress !== undefined && (
            <div className="mt-4 max-w-xl">
              <AnimatedBar value={progress} height={6} color="var(--color-warning)" track="rgb(255 255 255 / 0.18)" i={i} />
            </div>
          )}
          {sub && <p className="mt-2.5 text-[13px] text-white/80">{sub}</p>}
          {children}
          {link && (
            <Link to={link.to} className="mt-3 inline-flex items-center gap-1 text-[13px] font-semibold text-[var(--color-warning)] hover:underline">
              {link.label} <ChevronRight size={15} />
            </Link>
          )}
        </div>
      </div>
    </Entrance>
  );
};

/** Two or three choices in a grey track; the chosen one is a white pill. */
export function Segmented<T extends string>({ value, onChange, options, className = '' }: {
  value: T;
  onChange: (v: T) => void;
  options: ReadonlyArray<readonly [T, React.ReactNode]>;
  className?: string;
}) {
  return (
    <div className={`flex p-1 rounded-[var(--radius-button)] bg-[#E2E9E4] gap-1 ${className}`} role="tablist">
      {options.map(([key, label]) => (
        <button
          key={key}
          type="button"
          role="tab"
          aria-selected={value === key}
          onClick={() => onChange(key)}
          className={`flex-1 min-w-0 px-4 h-10 rounded-[10px] text-[13.5px] whitespace-nowrap transition-all duration-200 ${
            value === key
              ? 'bg-[var(--color-surface)] text-[var(--color-text)] font-semibold shadow-[0_2px_6px_rgb(16_36_29/0.1)]'
              : 'text-[var(--color-text-muted)] font-medium hover:text-[var(--color-text)]'
          }`}
        >
          {label}
        </button>
      ))}
    </div>
  );
}

/** Filter pills: the chosen one is dark. */
export function Chips<T extends string>({ value, onChange, options, className = '' }: {
  value: T;
  onChange: (v: T) => void;
  options: ReadonlyArray<readonly [T, React.ReactNode]>;
  className?: string;
}) {
  return (
    <div className={`flex gap-2 overflow-x-auto pb-1 -mb-1 ${className}`} role="tablist">
      {options.map(([key, label]) => (
        <button
          key={key}
          type="button"
          role="tab"
          aria-selected={value === key}
          onClick={() => onChange(key)}
          className={`shrink-0 h-9 px-4 rounded-full border text-[13px] font-medium whitespace-nowrap transition-colors duration-200 ${
            value === key
              ? 'bg-[var(--color-ink)] border-[var(--color-ink)] text-white shadow-[0_3px_8px_rgb(16_36_29/0.13)]'
              : 'bg-[var(--color-surface)] border-[var(--color-border)] text-[var(--color-text)] hover:border-[var(--color-neutral-300)]'
          }`}
        >
          {label}
        </button>
      ))}
    </div>
  );
}

/** An apartment code in the prototype's mint mono tag. */
export const AptTag: React.FC<{ code?: string | null }> = ({ code }) =>
  code ? (
    <span className="inline-flex items-center h-6 px-2 rounded-md bg-[var(--color-action-soft)] text-[var(--color-forest)] mono text-[11.5px] font-medium tracking-wide whitespace-nowrap">
      {code}
    </span>
  ) : (
    <span className="text-[var(--color-text-hint)]">-</span>
  );

/** A row with a tinted icon, title, sub-line and chevron ("Pending actions", notices). */
export const ActionRow: React.FC<{
  icon: LucideIcon;
  title: React.ReactNode;
  sub?: React.ReactNode;
  tone?: Tone;
  to?: string;
  onClick?: () => void;
  trailing?: React.ReactNode;
}> = ({ icon, title, sub, tone = 'green', to, onClick, trailing }) => {
  const inner = (
    <>
      <IconTile icon={icon} tone={tone} size={38} />
      <span className="flex-1 min-w-0">
        <span className="block text-[14.5px] font-semibold text-[var(--color-text)] truncate">{title}</span>
        {sub && <span className="block text-[12.5px] text-[var(--color-text-muted)] truncate">{sub}</span>}
      </span>
      {trailing ?? ((to || onClick) && <ChevronRight size={18} className="text-[var(--color-text-muted)] shrink-0" aria-hidden="true" />)}
    </>
  );
  const cls = 'flex items-center gap-3 py-3 px-1 rounded-[var(--radius-input)] transition-colors';
  if (to) return <Link to={to} className={`${cls} hover:bg-[var(--color-page)]`}>{inner}</Link>;
  if (onClick) return <button type="button" onClick={onClick} className={`${cls} w-full text-left hover:bg-[var(--color-page)]`}>{inner}</button>;
  return <div className={cls}>{inner}</div>;
};

/** A tile in the quick actions grid. */
export const QuickAction: React.FC<{ icon: LucideIcon; label: string; to?: string; onClick?: () => void; tone?: Tone; i?: number }> = ({
  icon,
  label,
  to,
  onClick,
  tone = 'green',
  i = 0,
}) => {
  const inner = (
    <span className="flex flex-col items-center justify-center gap-2 text-center h-full py-4 px-2">
      <IconTile icon={icon} tone={tone} size={46} />
      <span className="text-[12.5px] font-medium text-[var(--color-text)] leading-tight">{label}</span>
    </span>
  );
  const cls = 'card card-hover block h-full';
  return (
    <Entrance i={i} className="h-full">
      {to ? <Link to={to} className={cls}>{inner}</Link> : <button type="button" onClick={onClick} className={`${cls} w-full`}>{inner}</button>}
    </Entrance>
  );
};

/** The rounded search box with a magnifier. */
export const SearchField: React.FC<React.InputHTMLAttributes<HTMLInputElement>> = ({ className = '', ...props }) => (
  <label className={`relative block ${className}`}>
    <Search size={18} className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[var(--color-text-muted)] pointer-events-none" aria-hidden="true" />
    <input
      type="search"
      className="w-full h-12 pl-11 pr-4 rounded-[var(--radius-button)] border border-[var(--color-border)] bg-[var(--color-surface)] text-[15px] text-[var(--color-text)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
      {...props}
    />
  </label>
);

/** Muted small print under a table or a form ("Totals stay pinned at the bottom."). */
export const FootNote: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <p className="mt-3 text-xs text-[var(--color-text-muted)]">{children}</p>
);
