import React, { useState } from 'react';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Panel, Pill, Table, Td, Th } from '../../components/ui/Kit';
import { Modal } from '../../components/ui/Modal';
import { inputCls } from '../../components/ui/styles';
import { useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import { rupees } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { toPaise } from '../../services/money';
import { barPercent, monthlyCron, scheduleLabel } from '../../services/schedule';

/** WB3 (FT2, DS4 parity): monthly budgets per category with the over-budget banner, and recurring expenses. */

export interface BudgetCategory {
  id: string;
  name: string;
  monthlyBudgetPaise?: number | null;
  spentThisMonthPaise?: number | null;
  budgetUsedPercent?: number | null;
  overBudget?: boolean | null;
}

interface Recurring {
  id: string;
  categoryId: string;
  title: string;
  description?: string | null;
  amountPaise: number;
  vendorName?: string | null;
  cronExpression: string;
  nextRunAt?: string | null;
  active: boolean;
}

const BASE = '/admin/accounting/expenses';

export const OverBudgetBanner: React.FC<{ categories: BudgetCategory[] }> = ({ categories }) => {
  const over = categories.filter((c) => c.overBudget);
  if (over.length === 0) return null;
  return (
    <Alert kind="warning">
      Over budget this month: {over.map((c) => `${c.name} (${rupees(c.spentThisMonthPaise)} of ${rupees(c.monthlyBudgetPaise)})`).join(', ')}.
    </Alert>
  );
};

export const Budgets: React.FC<{ categories: BudgetCategory[]; write: boolean; onSaved: () => void }> = ({ categories, write, onSaved }) => {
  const [editing, setEditing] = useState<BudgetCategory | null>(null);
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);

  const open = (c: BudgetCategory) => {
    setEditing(c);
    setAmount(c.monthlyBudgetPaise ? String(c.monthlyBudgetPaise / 100) : '');
    setError('');
  };

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    // Empty clears the budget.
    const paise = amount.trim() === '' ? null : toPaise(amount);
    if (amount.trim() !== '' && (paise === null || paise <= 0)) {
      setError('Enter an amount in rupees, like 5000 or 5000.50, or leave it empty for no budget.');
      return;
    }
    setSaving(true);
    try {
      await api.put(`${BASE}/categories/${editing.id}/budget`, { monthlyBudgetPaise: paise });
      setEditing(null);
      onSaved();
    } catch (err) {
      setError(apiMessage(err, 'Could not save the budget.'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Panel title="Monthly budgets">
      <Table head={<><Th>Category</Th><Th right>Budget</Th><Th right>Spent this month</Th><Th>Used</Th>{write && <Th />}</>}>
        {categories.map((c) => (
          <tr key={c.id}>
            <Td>{c.name}</Td>
            <Td right mono>{c.monthlyBudgetPaise ? rupees(c.monthlyBudgetPaise) : '-'}</Td>
            <Td right mono>{rupees(c.spentThisMonthPaise ?? 0)}</Td>
            <Td>
              {c.monthlyBudgetPaise ? (
                <div className="flex items-center gap-2 min-w-[140px]">
                  <div className="h-2 flex-1 rounded bg-[var(--color-neutral-100)]" role="progressbar" aria-valuenow={barPercent(c.budgetUsedPercent)} aria-valuemin={0} aria-valuemax={100} aria-label={`${c.name} budget used`}>
                    <div className={`h-2 rounded ${c.overBudget ? 'bg-red-500' : 'bg-[var(--color-primary-600)]'}`} style={{ width: `${barPercent(c.budgetUsedPercent)}%` }} />
                  </div>
                  {c.overBudget ? <Pill tone="red">{c.budgetUsedPercent}%</Pill> : <span className="text-xs">{c.budgetUsedPercent ?? 0}%</span>}
                </div>
              ) : <span className="text-xs text-[var(--color-neutral-500)]">No budget</span>}
            </Td>
            {write && <Td right><Button variant="secondary" size="sm" onClick={() => open(c)}>Set budget</Button></Td>}
          </tr>
        ))}
      </Table>
      <Modal isOpen={editing !== null} onClose={() => setEditing(null)} title={`Budget for ${editing?.name ?? ''}`}>
        <form onSubmit={save} className="space-y-4">
          {error && <Alert>{error}</Alert>}
          <Field label="Monthly budget (₹)" hint="Leave empty to remove the budget.">
            <input className={inputCls} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder="e.g. 5000" />
          </Field>
          <div className="flex justify-end gap-3">
            <Button variant="secondary" type="button" onClick={() => setEditing(null)}>Cancel</Button>
            <Button type="submit" disabled={saving}>{saving ? 'Saving...' : 'Save budget'}</Button>
          </div>
        </form>
      </Modal>
    </Panel>
  );
};

export const RecurringExpenses: React.FC<{ categories: BudgetCategory[]; write: boolean }> = ({ categories, write }) => {
  const list = useLoad(async () => (await api.get<Recurring[]>(`${BASE}/recurring`)).data);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ categoryId: '', title: '', amount: '', vendorName: '', description: '', day: '1' });
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const [stopError, setStopError] = useState('');
  const nameOf = (id: string) => categories.find((c) => c.id === id)?.name ?? '-';

  const start = () => {
    setForm({ categoryId: categories[0]?.id ?? '', title: '', amount: '', vendorName: '', description: '', day: '1' });
    setError('');
    setOpen(true);
  };

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    const amountPaise = toPaise(form.amount);
    if (!form.categoryId) return setError('Choose a category.');
    if (!form.title.trim()) return setError('Give it a title.');
    if (amountPaise === null || amountPaise <= 0) return setError('Enter an amount in rupees, like 1200 or 1200.50.');
    setSaving(true);
    try {
      await api.post(`${BASE}/recurring`, {
        categoryId: form.categoryId,
        title: form.title.trim(),
        description: form.description.trim() || null,
        amountPaise,
        vendorName: form.vendorName.trim() || null,
        cronExpression: monthlyCron(Number(form.day)),
      });
      setOpen(false);
      list.reload();
    } catch (err) {
      setError(apiMessage(err, 'Could not save the recurring expense.'));
    } finally {
      setSaving(false);
    }
  };

  const stop = async (r: Recurring) => {
    if (!window.confirm(`Stop "${r.title}"? No more expenses will be posted for it. The ones already posted stay.`)) return;
    setStopError('');
    try {
      await api.delete(`${BASE}/recurring/${r.id}`);
    } catch (err) {
      setStopError(apiMessage(err, 'Could not stop the recurring expense.'));
    }
    list.reload();
  };

  return (
    <Panel title="Recurring expenses" actions={write && <Button onClick={start} disabled={categories.length === 0}>Add recurring expense</Button>}>
      {stopError && <Alert>{stopError}</Alert>}
      {list.error && <Alert>{list.error}</Alert>}
      {list.loading ? <Loading /> : !list.data?.length ? <Empty>No recurring expenses yet.</Empty> : (
        <Table head={<><Th>Title</Th><Th>Category</Th><Th>Vendor</Th><Th right>Amount</Th><Th>Schedule</Th><Th>Next run</Th>{write && <Th />}</>}>
          {list.data.map((r) => (
            <tr key={r.id}>
              <Td>{r.title}</Td>
              <Td>{nameOf(r.categoryId)}</Td>
              <Td>{r.vendorName || '-'}</Td>
              <Td right mono>{rupees(r.amountPaise)}</Td>
              <Td>{scheduleLabel(r.cronExpression)}{!r.active && <> <Pill>paused</Pill></>}</Td>
              <Td>{r.nextRunAt ? new Date(r.nextRunAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '-'}</Td>
              {write && <Td right><Button variant="secondary" size="sm" onClick={() => stop(r)}>Stop</Button></Td>}
            </tr>
          ))}
        </Table>
      )}
      <Modal isOpen={open} onClose={() => setOpen(false)} title="Add recurring expense">
        <form onSubmit={save} className="space-y-4">
          {error && <Alert>{error}</Alert>}
          <Field label="Category">
            <select className={inputCls} value={form.categoryId} onChange={(e) => setForm({ ...form, categoryId: e.target.value })}>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </Field>
          <Field label="Title"><input className={inputCls} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} placeholder="e.g. Security guard salary" /></Field>
          <Field label="Amount (₹)"><input className={inputCls} inputMode="decimal" value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} /></Field>
          <Field label="Vendor (optional)"><input className={inputCls} value={form.vendorName} onChange={(e) => setForm({ ...form, vendorName: e.target.value })} /></Field>
          <Field label="Description (optional)"><input className={inputCls} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></Field>
          <Field label="Day of the month" hint="Days 29 to 31 are not offered because shorter months would skip them.">
            <select className={inputCls} value={form.day} onChange={(e) => setForm({ ...form, day: e.target.value })}>
              {Array.from({ length: 28 }, (_, i) => <option key={i + 1} value={i + 1}>{i + 1}</option>)}
            </select>
          </Field>
          <div className="flex justify-end gap-3">
            <Button variant="secondary" type="button" onClick={() => setOpen(false)}>Cancel</Button>
            <Button type="submit" disabled={saving}>{saving ? 'Saving...' : 'Save'}</Button>
          </div>
        </form>
      </Modal>
    </Panel>
  );
};
