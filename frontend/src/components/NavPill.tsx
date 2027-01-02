import React, { useEffect, useRef, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import type { Me } from '../hooks/useMe';
import { initialsOf } from '../services/format';
import { ACCOUNT_GROUP, activeNavItem, navGroups } from '../services/navGroups';
import type { ShellNavItem } from '../services/navItems';
import { LogoMark } from './LogoMark';
import { NotificationBell } from './NotificationBell';

const ACTIVE = 'bg-[var(--color-action)]/15 font-semibold';
const IDLE = 'font-medium hover:bg-[var(--color-action)]/10';
const PANEL = 'absolute top-full mt-3 z-50 p-2 rounded-[22px] border border-[var(--color-border)] bg-[var(--color-surface)] shadow-[0_18px_44px_rgb(16_36_29/0.18)] al-drop';

const Chevron = () => (
  <svg aria-hidden="true" viewBox="0 0 24 24" className="h-3.5 w-3.5 shrink-0" fill="none" stroke="currentColor" strokeWidth={2.4}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M6 9l6 6 6-6" />
  </svg>
);

/** A button in the pill that opens a panel under it. Closes on a page change, a click outside and Escape. */
const PillMenu: React.FC<{
  button: React.ReactNode;
  label?: string;
  buttonClass: string;
  panelClass: string;
  className?: string;
  children: React.ReactNode;
}> = ({ button, label, buttonClass, panelClass, className = '', children }) => {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const { key } = useLocation();

  useEffect(() => setOpen(false), [key]);

  useEffect(() => {
    if (!open) return;
    const outside = (e: Event) => {
      if (!box.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      setOpen(false);
      trigger.current?.focus();
    };
    document.addEventListener('mousedown', outside);
    document.addEventListener('focusin', outside);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', outside);
      document.removeEventListener('focusin', outside);
      document.removeEventListener('keydown', onKey);
    };
  }, [open]);

  return (
    <div ref={box} className={className}>
      <button ref={trigger} type="button" aria-expanded={open} aria-label={label} onClick={() => setOpen((o) => !o)} className={buttonClass}>
        {button}
      </button>
      {open && <div className={`${PANEL} ${panelClass}`}>{children}</div>}
    </div>
  );
};

const MenuLink: React.FC<{ item: ShellNavItem; active: boolean }> = ({ item, active }) => (
  <Link to={item.to} aria-current={active ? 'page' : undefined} className={`flex items-center min-h-11 px-3.5 py-2 rounded-xl text-[15px] ${active ? ACTIVE : IDLE}`}>
    {item.label}
  </Link>
);

/**
 * The navigation of every signed-in page: a see-through pill that floats over the top of the page.
 * Wide screens show the categories; smaller ones show the current page, which opens the full list.
 */
export const NavPill: React.FC<{ nav: ShellNavItem[]; me: Me | null; badge?: string | null; onSignOut: () => void }> = ({ nav, me, badge, onSignOut }) => {
  const { pathname } = useLocation();
  const groups = navGroups(nav);
  const current = activeNavItem(nav, pathname);
  const categoryClass = (active: boolean) =>
    `flex items-center gap-1.5 h-11 px-4 rounded-full text-[15px] whitespace-nowrap transition-colors ${active ? ACTIVE : IDLE}`;

  return (
    <div className="fixed inset-x-0 top-[calc(1rem+env(safe-area-inset-top))] z-40 px-4 flex justify-center pointer-events-none">
      <nav aria-label="Main" className="nav-pill pointer-events-auto relative w-full max-w-md lg:w-auto lg:max-w-none flex items-center gap-1 p-1.5 rounded-full text-[var(--color-text)]">
        <Link to={nav[0].to} aria-label="ApartmentLedger home" className="w-11 h-11 shrink-0 rounded-full bg-[var(--color-forest)] p-2">
          <LogoMark />
        </Link>

        <div className="hidden lg:flex items-center gap-1 pl-1">
          {groups.map((g) => {
            const active = g.items.some((i) => i === current);
            return g.items.length === 1 ? (
              <Link key={g.label} to={g.items[0].to} aria-current={active ? 'page' : undefined} className={categoryClass(active)}>
                {g.label}
              </Link>
            ) : (
              <PillMenu key={g.label} className="relative" buttonClass={categoryClass(active)} panelClass="left-0 w-60" button={<>{g.label}<Chevron /></>}>
                {g.items.map((i) => <MenuLink key={i.to} item={i} active={i === current} />)}
              </PillMenu>
            );
          })}
          <span aria-hidden="true" className="w-px h-6 mx-1.5 bg-[var(--color-ink)]/15" />
        </div>

        <PillMenu
          className="lg:hidden flex-1 min-w-0"
          label={`${current?.label ?? 'Menu'}, show all pages`}
          buttonClass={`w-full h-11 px-3 rounded-full flex items-center justify-center gap-1.5 text-base font-semibold`}
          panelClass="inset-x-0 max-h-[calc(100dvh-11.5rem)] overflow-y-auto"
          button={<><span className="truncate">{current?.label ?? 'Menu'}</span><Chevron /></>}
        >
          {groups.map((g) => (g.items.length === 1 ? (
            <MenuLink key={g.label} item={g.items[0]} active={g.items[0] === current} />
          ) : (
            <section key={g.label} aria-label={g.label} className="pt-2">
              <p className="px-3.5 text-[13px] font-bold text-[var(--color-forest)]">{g.label}</p>
              <div className="grid grid-cols-2">
                {g.items.map((i) => <MenuLink key={i.to} item={i} active={i === current} />)}
              </div>
            </section>
          )))}
        </PillMenu>

        <NotificationBell />

        <PillMenu
          className="lg:relative shrink-0"
          label={me?.fullName ? `Account of ${me.fullName}` : 'Account'}
          buttonClass="w-11 h-11 rounded-full bg-[var(--color-primary-100)] text-[var(--color-forest-dark)] grid place-items-center text-sm font-bold"
          panelClass="right-0 w-64"
          button={initialsOf(me?.fullName)}
        >
          <div className="px-3.5 pt-1.5 pb-2.5">
            {me?.fullName && <p className="text-[15px] font-semibold break-words">{me.fullName}</p>}
            {badge && <p className="font-mono text-[12px] tracking-wide text-[var(--color-text-muted)]">{badge}</p>}
          </div>
          {nav.filter((i) => i.group === ACCOUNT_GROUP).map((i) => <MenuLink key={i.to} item={i} active={i === current} />)}
          <button type="button" onClick={onSignOut} className="w-full min-h-11 px-3.5 py-2 rounded-xl text-left text-[15px] font-medium text-[var(--color-danger)] hover:bg-[var(--color-danger-soft)]">
            Sign out
          </button>
        </PillMenu>
      </nav>
    </div>
  );
};
