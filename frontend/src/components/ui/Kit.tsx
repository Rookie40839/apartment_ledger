import React, { useState } from 'react';
import { Button } from './Button';
import { Modal } from './Modal';
import { inputCls } from './styles';
import { Segmented } from './Design';
import { pageCount, rangeLabel } from '../../services/paging';

/** WB3: the small pieces every admin and community page repeats. */

export const Panel: React.FC<{ title: React.ReactNode; actions?: React.ReactNode; children: React.ReactNode }> = ({ title, actions, children }) => (
  <section className="card al-enter overflow-hidden">
    <div className="px-4 sm:px-5 pt-4 pb-3 flex flex-wrap gap-3 justify-between items-center">
      <h2 className="text-[16px] font-bold text-[var(--color-text)]">{title}</h2>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
    <div className="px-4 sm:px-5 pb-5 space-y-4">{children}</div>
  </section>
);

export function Tabs<T extends string>({ value, onChange, tabs }: { value: T; onChange: (t: T) => void; tabs: ReadonlyArray<readonly [T, string]> }) {
  return <Segmented value={value} onChange={onChange} options={tabs} className="w-full sm:w-fit sm:min-w-[360px] overflow-x-auto" />;
}

export const Alert: React.FC<{ kind?: 'error' | 'success' | 'info' | 'warning'; children: React.ReactNode }> = ({ kind = 'error', children }) => {
  const cls = {
    error: 'bg-[var(--color-danger-soft)] text-[var(--color-danger)] border-[#F2C9C4]',
    success: 'bg-[var(--color-action-soft)] text-[var(--color-forest)] border-[#B3D4C2]',
    info: 'bg-[#E6EEF8] text-[#2D5B8C] border-[#C9D9EC]',
    warning: 'bg-[var(--color-warning-soft)] text-[#6B5A1E] border-[var(--color-warning)]',
  }[kind];
  return (
    <div className={`p-3 text-sm rounded-[var(--radius-input)] border ${cls}`} role={kind === 'error' ? 'alert' : 'status'}>
      {children}
    </div>
  );
};

export const Empty: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div className="text-center text-[14px] text-[var(--color-text-muted)] py-10">{children}</div>
);

export const Loading: React.FC = () => <Empty>Loading...</Empty>;

export const Th: React.FC<{ children?: React.ReactNode; right?: boolean }> = ({ children, right }) => (
  <th className={`py-3 pr-3 first:pl-1 font-mono text-[11px] font-medium uppercase tracking-wider ${right ? 'text-right' : ''}`}>{children}</th>
);
export const Td: React.FC<{ children?: React.ReactNode; right?: boolean; mono?: boolean; className?: string }> = ({ children, right, mono, className = '' }) => (
  <td className={`py-3.5 pr-3 first:pl-1 ${right ? 'text-right' : ''} ${mono ? 'font-mono text-xs' : ''} ${className}`}>{children}</td>
);

export const Table: React.FC<{ head: React.ReactNode; children: React.ReactNode }> = ({ head, children }) => (
  <div className="overflow-x-auto">
    <table className="w-full text-left border-collapse text-sm">
      <thead>
        <tr className="border-b border-[var(--color-neutral-200)] text-[var(--color-neutral-500)]">{head}</tr>
      </thead>
      <tbody className="[&>tr]:border-b [&>tr]:border-[var(--color-neutral-100)]">{children}</tbody>
    </table>
  </div>
);

/** Under a long list: which rows these are, and the way to the others. Nothing when it all fits on one page. */
export const Pager: React.FC<{ page?: { page: number; size: number; total: number } | null; busy?: boolean; onPage: (page: number) => void }> = ({ page, busy, onPage }) => {
  if (!page || page.total <= page.size) return null;
  return (
    <nav className="flex flex-wrap items-center justify-between gap-3 pt-4" aria-label="Pages">
      <p className="text-[13px] text-[var(--color-text-muted)] tnum" role="status">{rangeLabel(page)}</p>
      <div className="flex gap-2">
        <Button size="sm" variant="secondary" type="button" disabled={busy || page.page === 0} onClick={() => onPage(page.page - 1)}>Previous</Button>
        <Button size="sm" variant="secondary" type="button" disabled={busy || page.page + 1 >= pageCount(page)} onClick={() => onPage(page.page + 1)}>Next</Button>
      </div>
    </nav>
  );
};

export const Pill: React.FC<{ children: React.ReactNode; tone?: 'green' | 'yellow' | 'red' | 'grey' | 'blue' }> = ({ children, tone = 'grey' }) => {
  const cls = {
    green: 'bg-[var(--color-action-soft)] text-[var(--color-action)]',
    yellow: 'bg-[var(--color-warning-soft)] text-[#6B5A1E]',
    red: 'bg-[var(--color-danger-soft)] text-[var(--color-danger)]',
    grey: 'bg-[var(--color-neutral-100)] text-[var(--color-neutral-600)]',
    blue: 'bg-[#E6EEF8] text-[#2D5B8C]',
  }[tone];
  return (
    <span className={`inline-flex items-center gap-1.5 h-6 px-2.5 text-xs font-medium rounded-full whitespace-nowrap ${cls}`}>
      <span className="w-1.5 h-1.5 rounded-full bg-current" aria-hidden="true" />
      {children}
    </span>
  );
};

export const Field: React.FC<{ label: string; children: React.ReactNode; hint?: string }> = ({ label, children, hint }) => (
  <label className="block text-sm">
    <span className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">{label}</span>
    {children}
    {hint && <span className="block text-xs text-[var(--color-neutral-500)] mt-1">{hint}</span>}
  </label>
);

/**
 * Asks for a required reason or note, then runs `onConfirm`. Used wherever the server wants one
 * (void a bill, waive a late fee, reject a payment or a registration, status changes...).
 */
export const ReasonDialog: React.FC<{
  open: boolean;
  title: string;
  label?: string;
  confirmText: string;
  danger?: boolean;
  optional?: boolean;
  onClose: () => void;
  onConfirm: (reason: string) => Promise<void>;
  /** More fields, shown above the reason. */
  children?: React.ReactNode;
}> = ({ open, title, label = 'Reason', confirmText, danger, optional, onClose, onConfirm, children }) => {
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const close = () => {
    if (busy) return;
    setText('');
    setError('');
    onClose();
  };
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!optional && !text.trim()) return setError(`${label} is required.`);
    setBusy(true);
    setError('');
    try {
      await onConfirm(text.trim());
      setText('');
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal isOpen={open} onClose={close} title={title}>
      <form onSubmit={submit} className="space-y-4">
        {error && <Alert>{error}</Alert>}
        {children}
        <Field label={optional ? `${label} (optional)` : label}>
          <textarea className={inputCls} rows={3} value={text} onChange={(e) => setText(e.target.value)} autoFocus />
        </Field>
        <div className="flex justify-end gap-2">
          <Button type="button" variant="ghost" onClick={close} disabled={busy}>Cancel</Button>
          <Button type="submit" variant={danger ? 'danger' : 'primary'} isLoading={busy}>{confirmText}</Button>
        </div>
      </form>
    </Modal>
  );
};
