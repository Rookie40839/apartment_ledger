import React, { useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { Link } from 'react-router-dom';
import { useAuth } from '../../contexts/AuthContext';
import { useFlatOptions } from '../../hooks/useFlatOptions';
import { useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import type { Page } from '../../services/paging';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { FlatsNotice } from '../../components/FlatsNotice';
import { PaymentReview } from '../../components/PaymentReview';
import { type ConfirmPreview, confirmBody, needsReview } from '../../services/confirmPreview';
import { TO_CONFIRM_ROUTE } from '../../services/notificationLinks';
import { hasReference, outstandingPaise, todayInIndia } from '../../services/utrPayment';

export const RecordPayment: React.FC = () => {
  const { societyId } = useAuth();
  const [error, setError] = useState('');
  const [waiting, setWaiting] = useState(false); // a resident already submitted this UTR
  
  const [selectedFlatId, setSelectedFlatId] = useState('');
  const [selectedBillId, setSelectedBillId] = useState('');
  
  const [formData, setFormData] = useState({
    amount: '',
    paymentMethod: 'CASH',
    paymentDate: todayInIndia(),
    referenceId: '',
    notes: ''
  });
  
  const [submitting, setSubmitting] = useState(false);
  const [successMessage, setSuccessMessage] = useState('');
  const [review, setReview] = useState<ConfirmPreview | null>(null);

  const flats = useFlatOptions();

  /** The unpaid bills of the chosen apartment. */
  const unpaid = useLoad(async () => (selectedFlatId
    ? (await api.get<Page<any>>('/admin/accounting/bills/page', { params: { filter: 'DUE', flatId: selectedFlatId, size: 200 } })).data.items
    : []), [selectedFlatId]);
  const residentBills = unpaid.data ?? [];

  const payload = () => ({
    societyId,
    billId: selectedBillId,
    amountPaise: Math.round(parseFloat(formData.amount) * 100),
    paymentMethod: formData.paymentMethod,
    paymentDate: formData.paymentDate,
    referenceId: hasReference(formData.paymentMethod) ? formData.referenceId.trim() : '',
    notes: formData.notes
  });

  /** L1: a payment dated before a late fee was charged removes it; the form says so before recording. */
  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setWaiting(false);
    setSuccessMessage('');
    const { billId, amountPaise, paymentDate } = payload();
    try {
      const preview = (await api.get<ConfirmPreview>('/admin/accounting/payments/offline/preview', {
        params: { billId, amountPaise, paymentDate },
      })).data;
      if (needsReview(preview)) return setReview(preview);
      await record(preview);
    } catch (err: any) {
      setError(err?.response?.data?.message || err.message || 'Failed to record payment');
    }
  };

  const record = async (preview: ConfirmPreview) => {
    setSubmitting(true);
    try {
      await api.post('/admin/accounting/payments/offline', { ...payload(), ...confirmBody(preview) }).catch((e) => {
        setWaiting(e?.response?.status === 409 && /already submitted this UTR/i.test(e.response.data?.message ?? ''));
        throw new Error(e?.response?.data?.message || 'Failed to record payment');
      });
      
      setSuccessMessage('Payment recorded successfully!');
      setFormData({ ...formData, amount: '', referenceId: '', notes: '' });
      setSelectedBillId('');
      setSelectedFlatId('');
    } catch (err: any) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Accounts · Admin" title="Record payment" subtitle="Cash, cheque, UPI or bank transfer received outside the app." />
    <div className="card al-enter overflow-hidden max-w-2xl">

      <div className="p-6">
        {(error || unpaid.error) && (
          <div className="mb-6 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">
            {error || unpaid.error}
            {waiting && <> <Link to={TO_CONFIRM_ROUTE} className="font-semibold underline">Open payments to confirm</Link></>}
          </div>
        )}
        {successMessage && (
          <div className="mb-6 p-3 text-sm bg-[var(--color-action-soft)] text-[var(--color-forest)] border border-[#B3D4C2] rounded-[var(--radius-input)]">
            {successMessage}
          </div>
        )}

        <FlatsNotice options={flats} />
        {flats.loading && !flats.loaded ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading flats...</div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-5">
            <div>
              <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Apt Code</label>
              <select 
                className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
                value={selectedFlatId}
                onChange={(e) => {
                  setSelectedFlatId(e.target.value);
                  setSelectedBillId('');
                }}
                required
              >
                <option value="">Select an Apartment</option>
                {flats.flats.map(f => (
                  <option key={f.id} value={f.id}>{f.name}</option>
                ))}
              </select>
            </div>
            
            {selectedFlatId && !unpaid.error && (
              <div>
                <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Select Pending Bill</label>
                {unpaid.loading ? (
                  <div className="text-sm text-[var(--color-neutral-500)]">Loading bills...</div>
                ) : residentBills.length === 0 ? (
                  <div className="text-sm text-[var(--color-neutral-500)]">
                    This apartment has no unpaid bill, and a payment is recorded against a bill.{' '}
                    <Link to="/admin/billing/generate" className="font-semibold underline">Generate bills</Link>
                  </div>
                ) : (
                  <select 
                    className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
                    value={selectedBillId}
                    onChange={(e) => {
                      setSelectedBillId(e.target.value);
                      const bill = residentBills.find(b => b.id === e.target.value);
                      if (bill) {
                        const duePaise = outstandingPaise(bill);
                        setFormData({ ...formData, amount: (duePaise / 100).toFixed(2) });
                      }
                    }}
                    required
                  >
                    <option value="">Select a Bill</option>
                    {residentBills.map(bill => {
                      const due = (outstandingPaise(bill) / 100).toFixed(2);
                      const month = new Date(bill.billingMonth).toLocaleDateString(undefined, { month: 'long', year: 'numeric' });
                      return (
                        <option key={bill.id} value={bill.id}>
                          {month}{bill.billType === 'SPECIAL_CHARGE' ? ` (${bill.description || 'special charge'})` : ''} - Due: ₹{due} ({bill.status})
                        </option>
                      );
                    })}
                  </select>
                )}
              </div>
            )}

            <div className="grid grid-cols-2 gap-4">
              <div>
                <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Payment Method</label>
                <select 
                  className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
                  value={formData.paymentMethod}
                  onChange={(e) => setFormData({ ...formData, paymentMethod: e.target.value })}
                  required
                >
                  <option value="CASH">CASH</option>
                  <option value="CHEQUE">CHEQUE</option>
                  <option value="UPI">UPI</option>
                  <option value="NEFT">NEFT</option>
                  <option value="BANK_TRANSFER">BANK TRANSFER</option>
                </select>
              </div>
              <div>
                <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Date</label>
                <Input
                  type="date"
                  required
                  value={formData.paymentDate}
                  onChange={(e) => setFormData({ ...formData, paymentDate: e.target.value })}
                />
              </div>
            </div>

            <div>
              <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Amount Paid (₹)</label>
              <Input
                type="number"
                step="0.01"
                required
                placeholder="e.g. 1500.00"
                value={formData.amount}
                onChange={(e) => setFormData({ ...formData, amount: e.target.value })}
              />
            </div>
            
            {hasReference(formData.paymentMethod) && <div>
              <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Reference ID (Cheque / Txn No)</label>
              <Input
                type="text"
                placeholder="Optional"
                value={formData.referenceId}
                onChange={(e) => setFormData({ ...formData, referenceId: e.target.value })}
              />
            </div>}
            
            <div>
              <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Notes</label>
              <Input
                type="text"
                placeholder="Optional notes..."
                value={formData.notes}
                onChange={(e) => setFormData({ ...formData, notes: e.target.value })}
              />
            </div>

            <div className="pt-4">
              <Button type="submit" className="w-full" disabled={submitting || !selectedBillId}>
                {submitting ? 'Recording...' : 'Record Payment'}
              </Button>
            </div>
          </form>
        )}
      </div>
      <PaymentReview
        preview={review}
        title="Record payment"
        verb="Recording"
        action="Record payment"
        onClose={() => setReview(null)}
        onConfirm={record}
      />
    </div>
    </div>
  );
};
