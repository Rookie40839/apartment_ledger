import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';
import api from '../../services/api';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Modal } from '../../components/ui/Modal';
import { canWriteAccounts } from '../../services/permissions';
import { toPaise } from '../../services/money';
import { Budgets, OverBudgetBanner, RecurringExpenses, type BudgetCategory } from './ExpensePlanning';
import { todayInIndia } from '../../services/utrPayment';

type ExpenseCategory = BudgetCategory;

export const Expenses: React.FC = () => {
  const { societyId, role } = useAuth();
  const write = canWriteAccounts(role);
  const [expenses, setExpenses] = useState<any[]>([]);
  const [categories, setCategories] = useState<ExpenseCategory[]>([]);
  const [loading, setLoading] = useState(true);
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
    description: '',
    invoiceFileName: ''
  });
  const [submitting, setSubmitting] = useState(false);

  const fetchExpenses = async () => {
    try {
      const data = (await api.get('/admin/accounting/expenses').catch(() => {
        throw new Error('Failed to fetch expenses');
      })).data;
      setExpenses(data);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  const fetchCategories = async () => {
    try {
      const data: ExpenseCategory[] = (await api.get('/admin/accounting/expenses/categories').catch(() => {
        throw new Error('Failed to fetch expense categories');
      })).data;
      setCategories(data);
      setFormData(prev => (prev.categoryId ? prev : { ...prev, categoryId: data[0]?.id || '' }));
    } catch (err: any) {
      setError(err.message);
    }
  };

  useEffect(() => {
    if (societyId) {
      fetchExpenses();
      fetchCategories();
    }
  }, [societyId]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    try {
      if (!formData.categoryId) {
        alert('Please select a category');
        setSubmitting(false);
        return;
      }
      const amountPaise = toPaise(formData.amount);
      if (amountPaise === null || amountPaise <= 0) {
        alert('Enter an amount in rupees, like 1500 or 1500.50');
        setSubmitting(false);
        return;
      }
      const payload = {
        societyId,
        categoryId: formData.categoryId,
        expenseDate: formData.expenseDate,
        amountPaise,
        vendor: formData.vendor,
        description: formData.description,
        invoiceFileName: formData.invoiceFileName
      };
      
      await api.post('/admin/accounting/expenses', payload).catch(() => {
        throw new Error('Failed to add expense');
      });
      
      await fetchExpenses();
      await fetchCategories();
      setIsModalOpen(false);
      setFormData({ ...formData, amount: '', vendor: '', description: '', invoiceFileName: '' });
    } catch (err: any) {
      alert(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-6">
    <OverBudgetBanner categories={categories} />
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Society Expenses</h2>
        {write && <Button onClick={() => setIsModalOpen(true)}>Add Expense</Button>}
      </div>

      <div className="p-6">
        {error && (
          <div className="mb-6 p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
            {error}
          </div>
        )}

        {loading ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading expenses...</div>
        ) : expenses.length === 0 ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">No expenses recorded yet.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                  <th className="pb-3 font-medium">Date</th>
                  <th className="pb-3 font-medium">Vendor</th>
                  <th className="pb-3 font-medium">Description</th>
                  <th className="pb-3 font-medium">Amount</th>
                  <th className="pb-3 font-medium">Invoice</th>
                </tr>
              </thead>
              <tbody className="text-sm">
                {expenses.map((expense) => (
                  <tr key={expense.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)]">
                    <td className="py-3 text-[var(--color-neutral-600)]">{expense.expenseDate}</td>
                    <td className="py-3 font-medium text-[var(--color-neutral-900)]">{expense.vendor || '-'}</td>
                    <td className="py-3 text-[var(--color-neutral-600)]">{expense.description}</td>
                    <td className="py-3 font-medium text-[var(--color-neutral-900)]">₹{(expense.amountPaise / 100).toFixed(2)}</td>
                    <td className="py-3">
                      {expense.invoiceS3Key ? (
                        <a href="#" className="text-[var(--color-primary-600)] hover:underline" onClick={(e) => {
                          e.preventDefault();
                          alert('Mock: Download Invoice ' + expense.invoiceS3Key);
                        }}>View</a>
                      ) : '-'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <Modal isOpen={isModalOpen} onClose={() => setIsModalOpen(false)} title="Add Expense">
        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Category</label>
            <select
              required
              value={formData.categoryId}
              onChange={(e) => setFormData({ ...formData, categoryId: e.target.value })}
              className="w-full px-4 py-2 bg-[var(--color-neutral-50)] border border-[var(--color-neutral-300)] rounded-lg focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent outline-none transition-all"
            >
              <option value="" disabled>Select a category</option>
              {categories.map(c => (
                <option key={c.id} value={c.id}>{c.name}</option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Date</label>
            <Input
              type="date"
              required
              value={formData.expenseDate}
              onChange={(e) => setFormData({ ...formData, expenseDate: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Amount (₹)</label>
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
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Vendor</label>
            <Input
              type="text"
              placeholder="Vendor Name"
              value={formData.vendor}
              onChange={(e) => setFormData({ ...formData, vendor: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Description</label>
            <Input
              type="text"
              required
              placeholder="Expense Description"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Invoice / Receipt (Mock Upload)</label>
            <Input
              type="file"
              onChange={(e) => setFormData({ ...formData, invoiceFileName: e.target.files?.[0]?.name || '' })}
            />
          </div>
          <div className="pt-4 flex justify-end gap-3">
            <Button variant="secondary" type="button" onClick={() => setIsModalOpen(false)}>Cancel</Button>
            <Button type="submit" disabled={submitting}>
              {submitting ? 'Saving...' : 'Add Expense'}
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
