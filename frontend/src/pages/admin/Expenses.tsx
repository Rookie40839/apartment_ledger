import React, { useState, useEffect } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { useAuth } from '../../contexts/AuthContext';
import api from '../../services/api';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Modal } from '../../components/ui/Modal';
import { Pager, ReasonDialog } from '../../components/ui/Kit';
import { orThrowMessage, useLoad } from '../../hooks/useLoad';
import { canWriteAccounts } from '../../services/permissions';
import { toPaise } from '../../services/money';
import type { Page } from '../../services/paging';
import { Budgets, OverBudgetBanner, RecurringExpenses, type BudgetCategory } from './ExpensePlanning';
import { todayInIndia } from '../../services/utrPayment';
import { apiStatus } from '../../services/errors';
import { putPresigned, openSignedUrl } from '../../services/files';
import { INVOICE_TYPES, invoiceFileProblem, invoiceMessage, openInvoice, saveExpense } from '../../services/invoices';

type ExpenseCategory = BudgetCategory;

export const Expenses: React.FC = () => {
  const { societyId, role } = useAuth();
  const write = canWriteAccounts(role);
  const [categories, setCategories] = useState<ExpenseCategory[]>([]);
  const [error, setError] = useState('');
  
  const [isModalOpen, setIsModalOpen] = useState(false);
  // categoryId used to be hardcoded to a fake UUID that no society ever actually
  // had a row for, so every "Add Expense" failed an FK constraint on the backend.
  // It's now populated from the real categories fetched below.
  const [formData, setFormData] = useState({
    categoryId: '',
    expenseDate: todayInIndia(),
    amount: '',
    vendor: '',
    description: ''
  });
  const [invoice, setInvoice] = useState<File | null>(null);
  const [formError, setFormError] = useState('');
  const [notice, setNotice] = useState('');
  const [submitting, setSubmitting] = useState<'' | 'upload' | 'save'>('');

  const [page, setPage] = useState(0);
  const list = useLoad(async () => (await api.get<Page<any>>('/admin/accounting/expenses/page', { params: { page } })).data, [societyId, page]);
  const expenses = list.data?.items ?? [];

  const fetchCategories = async () => {
    try {
      const data: ExpenseCategory[] = (await api.get('/admin/accounting/expenses/categories').catch(() => {
        throw new Error('Failed to fetch expense categories');
      })).data;
      setCategories(data);
      setError('');
      setFormData(prev => (prev.categoryId ? prev : { ...prev, categoryId: data[0]?.id || '' }));
    } catch (err: any) {
      setError(err.message);
    }
  };

  useEffect(() => {
    if (societyId) {
      fetchCategories();
    }
  }, [societyId]);

  /** L4: the invoice goes to S3 first; if that fails, nothing is saved and the form keeps what was typed. */
  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError('');
    if (!formData.categoryId) return setFormError('Choose a category.');
    const amountPaise = toPaise(formData.amount);
    if (amountPaise === null || amountPaise <= 0) return setFormError('Enter an amount in rupees, like 1500 or 1500.50.');
    setSubmitting(invoice ? 'upload' : 'save');
    try {
      await saveExpense({
        uploadUrl: async (file: File) => (await api.get<{ url: string; s3Key: string }>('/admin/accounting/expenses/invoice-upload-url', {
          params: { fileName: file.name, contentType: file.type.toLowerCase(), sizeBytes: file.size },
        })).data,
        put: (url: string, file: File) => putPresigned(url, file, file.type.toLowerCase()),
        post: async (expense) => {
          setSubmitting('save');
          await api.post('/admin/accounting/expenses', expense);
        },
      }, {
        societyId,
        categoryId: formData.categoryId,
        expenseDate: formData.expenseDate,
        amountPaise,
        vendor: formData.vendor,
        description: formData.description,
      }, invoice);
      await list.reload();
      await fetchCategories();
      setIsModalOpen(false);
      setFormData({ ...formData, amount: '', vendor: '', description: '' });
      setInvoice(null);
    } catch (err) {
      setFormError(invoiceMessage(err, 'Could not save the expense.'));
    } finally {
      setSubmitting('');
    }
  };

  const [deleting, setDeleting] = useState<{ id: string; description: string } | null>(null);

  const viewInvoice = async (expenseId: string) => {
    setNotice('');
    try {
      await openInvoice({
        downloadUrl: async (id) => (await api.get<{ url: string }>(`/admin/accounting/expenses/${id}/invoice-url`)).data.url,
        open: openSignedUrl,
      }, expenseId);
    } catch (err) {
      setNotice(apiStatus(err) === 404 ? 'This expense has no invoice.' : invoiceMessage(err, 'Could not open the invoice.'));
    }
  };

  return (
    <div className="space-y-5">
    <PageHeader eyebrow="Accounts · Admin" title="Expenses" subtitle="Record, categorise and track society spending against each budget." />
    <OverBudgetBanner categories={categories} />
    <div className="card al-enter overflow-hidden">
      <div className="px-5 pt-5 pb-1 flex justify-between items-center gap-3">
        <h2 className="text-[16px] font-bold text-[var(--color-text)]">History</h2>
        {write && <Button onClick={() => setIsModalOpen(true)}>Add expense</Button>}
      </div>

      <div className="p-6">
        {(error || list.error) && (
          <div className="mb-6 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
            {error || list.error}
          </div>
        )}

        {notice && (
          <div role="alert" className="mb-6 p-4 bg-amber-50 text-amber-900 border border-amber-200 rounded-lg">
            {notice}
          </div>
        )}

        {list.loading && !list.data ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading expenses...</div>
        ) : expenses.length === 0 ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">No expenses recorded yet.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-[var(--color-neutral-200)] text-[var(--color-neutral-500)] font-mono text-[11px] uppercase tracking-wider">
                  <th className="pb-3 font-medium">Date</th>
                  <th className="pb-3 font-medium">Vendor</th>
                  <th className="pb-3 font-medium">Description</th>
                  <th className="pb-3 font-medium">Amount</th>
                  <th className="pb-3 font-medium">Invoice</th>
                  {write && <th />}
                </tr>
              </thead>
              <tbody className="text-sm">
                {expenses.map((expense) => (
                  <tr key={expense.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-page)]/60">
                    <td className="py-3 text-[var(--color-neutral-600)]">{expense.expenseDate}</td>
                    <td className="py-3 font-medium text-[var(--color-neutral-900)]">{expense.vendor || '-'}</td>
                    <td className="py-3 text-[var(--color-neutral-600)]">{expense.description}</td>
                    <td className="py-3 font-medium text-[var(--color-neutral-900)]">₹{(expense.amountPaise / 100).toFixed(2)}</td>
                    <td className="py-3">
                      {expense.invoiceS3Key ? (
                        <button type="button" className="text-[var(--color-primary-600)] hover:underline" onClick={() => viewInvoice(expense.id)}>View</button>
                      ) : '-'}
                    </td>
                    {write && (
                      <td className="py-3 text-right">
                        <Button size="sm" variant="ghost" onClick={() => setDeleting(expense)}>Delete</Button>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
            <Pager page={list.data} busy={list.loading} onPage={setPage} />
          </div>
        )}
      </div>

      <ReasonDialog
        open={!!deleting}
        title={`Delete expense: ${deleting?.description ?? ''}`}
        confirmText="Delete expense"
        danger
        onClose={() => setDeleting(null)}
        onConfirm={async (reason) => {
          await orThrowMessage(api.delete(`/admin/accounting/expenses/${deleting!.id}`, { params: { reason } }));
          await Promise.all([list.reload(), fetchCategories()]);
        }}
      />

      <Modal isOpen={isModalOpen} onClose={() => setIsModalOpen(false)} title="Add Expense">
        <form onSubmit={handleSubmit} className="space-y-4">
          {formError && (
            <div role="alert" className="p-3 bg-red-50 text-red-800 border border-red-200 rounded-lg text-sm">{formError}</div>
          )}
          {categories.length === 0 && (
            <div role="alert" className="p-3 bg-amber-50 text-amber-900 border border-amber-200 rounded-lg text-sm">
              The expense categories did not load, so none can be chosen.{' '}
              <button type="button" className="font-semibold underline" onClick={fetchCategories}>Try again</button>
            </div>
          )}
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Category</label>
            <select
              required
              value={formData.categoryId}
              onChange={(e) => setFormData({ ...formData, categoryId: e.target.value })}
              className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
            >
              <option value="" disabled>Select a category</option>
              {categories.map(c => (
                <option key={c.id} value={c.id}>{c.name}</option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Date</label>
            <Input
              type="date"
              required
              value={formData.expenseDate}
              onChange={(e) => setFormData({ ...formData, expenseDate: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Amount (₹)</label>
            <Input
              type="text"
              inputMode="decimal"
              required
              placeholder="e.g. 1500.00"
              value={formData.amount}
              onChange={(e) => setFormData({ ...formData, amount: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Vendor</label>
            <Input
              type="text"
              placeholder="Vendor Name"
              value={formData.vendor}
              onChange={(e) => setFormData({ ...formData, vendor: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Description</label>
            <Input
              type="text"
              required
              placeholder="Expense Description"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
            />
          </div>
          <div>
            <label htmlFor="expense-invoice" className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Invoice / receipt (optional)</label>
            <Input
              id="expense-invoice"
              type="file"
              accept={INVOICE_TYPES.join(',')}
              onChange={(e) => {
                const file = e.target.files?.[0] ?? null;
                const problem = file && invoiceFileProblem(file);
                setFormError(problem || '');
                setInvoice(problem ? null : file);
                if (problem) e.target.value = '';
              }}
            />
            <p className="text-xs text-[var(--color-neutral-500)] mt-1">PDF, PNG, JPEG or WebP, up to 5 MB.</p>
          </div>
          <div className="pt-4 flex justify-end gap-3">
            <Button variant="secondary" type="button" onClick={() => setIsModalOpen(false)}>Cancel</Button>
            <Button type="submit" disabled={!!submitting}>
              {submitting === 'upload' ? 'Uploading invoice...' : submitting === 'save' ? 'Saving...' : 'Add Expense'}
            </Button>
          </div>
        </form>
      </Modal>
    </div>
    {categories.length > 0 && <Budgets categories={categories} write={write} onSaved={fetchCategories} />}
    <RecurringExpenses categories={categories} write={write} />
    </div>
  );
};
