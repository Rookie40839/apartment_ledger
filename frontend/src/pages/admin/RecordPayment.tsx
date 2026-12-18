import React, { useState, useEffect, useMemo } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../../contexts/AuthContext';
import api from '../../services/api';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { PaymentReview } from '../../components/PaymentReview';
import { type ConfirmPreview, confirmBody, needsReview } from '../../services/confirmPreview';
import { TO_CONFIRM_ROUTE } from '../../services/notificationLinks';
import { outstandingPaise } from '../../services/utrPayment';
import { todayInIndia } from '../../services/utrPayment';

export const RecordPayment: React.FC = () => {
  const { societyId } = useAuth();
  const [bills, setBills] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [waiting, setWaiting] = useState(false); // a resident already submitted this UTR
  
  const [selectedAptCode, setSelectedAptCode] = useState('');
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

  useEffect(() => {
    const fetchBills = async () => {
      try {
        const data = (await api.get('/admin/accounting/bills').catch(() => {
          throw new Error('Failed to fetch bills');
        })).data;
        setBills(data);
      } catch (err: any) {
        setError(err.message);
      } finally {
        setLoading(false);
      }
    };
    if (societyId) fetchBills();
  }, [societyId]);

  // Unique apt codes for autocomplete/dropdown
  const aptCodes = useMemo(() => {
    return Array.from(new Set(bills.map(b => b.aptCode))).sort();
  }, [bills]);

  // Bills for selected apt code
  const residentBills = useMemo(() => {
    return bills.filter(b => b.aptCode === selectedAptCode && (b.status === 'PENDING' || b.status === 'PARTIALLY_PAID' || b.status === 'OVERDUE'));
  }, [bills, selectedAptCode]);

  const payload = () => ({
    societyId,
    billId: selectedBillId,
    amountPaise: Math.round(parseFloat(formData.amount) * 100),
    paymentMethod: formData.paymentMethod,
    paymentDate: formData.paymentDate,
    referenceId: formData.referenceId,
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
      setSelectedAptCode('');
      
      // We should ideally refetch bills, but skipping for simplicity
    } catch (err: any) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden max-w-2xl mx-auto">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">Record Offline Payment</h2>
      </div>

      <div className="p-6">
        {error && (
          <div className="mb-6 p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
            {error}
            {waiting && <> <Link to={TO_CONFIRM_ROUTE} className="font-semibold underline">Open payments to confirm</Link></>}
          </div>
        )}
        {successMessage && (
          <div className="mb-6 p-4 bg-green-50 text-green-800 border border-green-200 rounded-lg">
            {successMessage}
          </div>
        )}

        {loading ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading bills...</div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-5">
            <div>
              <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Apt Code</label>
              <select 
                className="w-full px-4 py-2 border border-[var(--color-neutral-300)] rounded-lg focus:ring-2 focus:ring-[var(--color-primary-500)] focus:outline-none"
                value={selectedAptCode}
                onChange={(e) => {
                  setSelectedAptCode(e.target.value);
                  setSelectedBillId('');
                }}
                required
              >
                <option value="">Select an Apartment</option>
                {aptCodes.map(code => (
                  <option key={code} value={code as string}>{code as string}</option>
                ))}
              </select>
            </div>
            
            {selectedAptCode && (
              <div>
                <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Select Pending Bill</label>
                {residentBills.length === 0 ? (
                  <div className="text-sm text-[var(--color-neutral-500)]">No pending bills for this apartment.</div>
                ) : (
                  <select 
                    className="w-full px-4 py-2 border border-[var(--color-neutral-300)] rounded-lg focus:ring-2 focus:ring-[var(--color-primary-500)] focus:outline-none"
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
                          {month} - Due: ₹{due} ({bill.status})
                        </option>
                      );
                    })}
                  </select>
                )}
              </div>
            )}

            <div className="grid grid-cols-2 gap-4">
              <div>
                <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Payment Method</label>
                <select 
                  className="w-full px-4 py-2 border border-[var(--color-neutral-300)] rounded-lg focus:ring-2 focus:ring-[var(--color-primary-500)] focus:outline-none"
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
                <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Date</label>
                <Input
                  type="date"
                  required
                  value={formData.paymentDate}
                  onChange={(e) => setFormData({ ...formData, paymentDate: e.target.value })}
                />
              </div>
            </div>

            <div>
              <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Amount Paid (₹)</label>
              <Input
                type="number"
                step="0.01"
                required
                placeholder="e.g. 1500.00"
                value={formData.amount}
                onChange={(e) => setFormData({ ...formData, amount: e.target.value })}
              />
            </div>
            
            <div>
              <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Reference ID (Cheque / Txn No)</label>
              <Input
                type="text"
                placeholder="Optional"
                value={formData.referenceId}
                onChange={(e) => setFormData({ ...formData, referenceId: e.target.value })}
              />
            </div>
            
            <div>
              <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Notes</label>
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
  );
};
