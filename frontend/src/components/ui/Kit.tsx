import React, { useState } from 'react';
import { Button } from './Button';
import { Modal } from './Modal';
import { inputCls } from './styles';

/** WB3: the small pieces every admin and community page repeats. */

export const Panel: React.FC<{ title: React.ReactNode; actions?: React.ReactNode; children: React.ReactNode }> = ({ title, actions, children }) => (
  <section className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
    <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] bg-[var(--color-neutral-50)] flex flex-wrap gap-3 justify-between items-center">
      <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">{title}</h2>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
    <div className="p-6 space-y-4">{children}</div>
  </section>
);

export function Tabs<T extends string>({ value, onChange, tabs }: { value: T; onChange: (t: T) => void; tabs: ReadonlyArray<readonly [T, string]> }) {
  return (
    <div className="flex flex-wrap p-1 bg-[var(--color-neutral-100)] rounded-lg w-fit gap-1" role="tablist">
      {tabs.map(([key, label]) => (
        <button
          key={key}
          role="tab"
          aria-selected={value === key}
          onClick={() => onChange(key)}
          className={`px-4 py-2 text-sm font-medium rounded-md transition-all ${
            value === key ? 'bg-white text-[var(--color-primary-600)] shadow-sm' : 'text-[var(--color-neutral-500)] hover:text-[var(--color-neutral-700)]'
          }`}
        >
          {label}
        </button>
      ))}
    </div>
  );
}

export const Alert: React.FC<{ kind?: 'error' | 'success' | 'info' | 'warning'; children: React.ReactNode }> = ({ kind = 'error', children }) => {
  const cls = {
    error: 'bg-red-50 text-red-800 border-red-200',
    success: 'bg-green-50 text-green-800 border-green-200',
    info: 'bg-blue-50 text-blue-800 border-blue-200',
    warning: 'bg-yellow-50 text-yellow-800 border-yellow-200',
  }[kind];
  return (
    <div className={`p-3 text-sm rounded-lg border ${cls}`} role={kind === 'error' ? 'alert' : 'status'}>
      {children}
    </div>
  );
};

export const Empty: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div className="text-center text-[var(--color-neutral-500)] py-8">{children}</div>
);

export const Loading: React.FC = () => <Empty>Loading...</Empty>;

export const Th: React.FC<{ children?: React.ReactNode; right?: boolean }> = ({ children, right }) => (
  <th className={`pb-3 pr-3 font-medium ${right ? 'text-right' : ''}`}>{children}</th>
);
export const Td: React.FC<{ children?: React.ReactNode; right?: boolean; mono?: boolean; className?: string }> = ({ children, right, mono, className = '' }) => (
  <td className={`py-3 pr-3 ${right ? 'text-right' : ''} ${mono ? 'font-mono text-xs' : ''} ${className}`}>{children}</td>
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

export const Pill: React.FC<{ children: React.ReactNode; tone?: 'green' | 'yellow' | 'red' | 'grey' | 'blue' }> = ({ children, tone = 'grey' }) => {
  const cls = {
    green: 'bg-green-100 text-green-700',
    yellow: 'bg-yellow-100 text-yellow-700',
    red: 'bg-red-100 text-red-700',
    grey: 'bg-[var(--color-neutral-100)] text-[var(--color-neutral-600)]',
    blue: 'bg-blue-100 text-blue-700',
  }[tone];
  return <span className={`px-2 py-0.5 text-xs font-medium rounded-full whitespace-nowrap ${cls}`}>{children}</span>;
};

export const Field: React.FC<{ label: string; children: React.ReactNode; hint?: string }> = ({ label, children, hint }) => (
  <label className="block text-sm">
    <span className="block font-medium text-[var(--color-neutral-700)] mb-1">{label}</span>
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
}> = ({ open, title, label = 'Reason', confirmText, danger, optional, onClose, onConfirm }) => {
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
