import React, { useState, useEffect } from 'react';
import { useAuth } from '../../contexts/AuthContext';
import { useRazorpay } from 'react-razorpay';

export const MyDues: React.FC = () => {
  const { flatId, token } = useAuth();
  const [bills, setBills] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [isProcessing, setIsProcessing] = useState(false);
  const { Razorpay } = useRazorpay();

  useEffect(() => {
    const fetchMyBills = async () => {
      try {
        const response = await fetch(`/api/resident/accounting/bills/flat/${flatId}`, {
          headers: {
            'Authorization': `Bearer ${token}`
          }
        });
        if (!response.ok) throw new Error('Failed to fetch your bills');
        const data = await response.json();
        setBills(data);
      } catch (err: any) {
        setError(err.message);
      } finally {
        setLoading(false);
      }
    };

    if (flatId) {
      fetchMyBills();
    } else {
        setLoading(false);
        setError("Flat ID not found in session.");
    }
  }, [flatId, token]);

  const totalDue = bills.reduce((acc, bill) => {
      if (bill.status === 'PENDING' || bill.status === 'OVERDUE' || bill.status === 'PARTIALLY_PAID') {
          return acc + (bill.totalPaise - bill.amountPaidPaise);
      }
      return acc;
  }, 0);

  // We find the first pending bill to pay for simplicity
  const pendingBill = bills.find(b => b.status === 'PENDING' || b.status === 'OVERDUE' || b.status === 'PARTIALLY_PAID');

  const handlePayNow = async () => {
      if (!pendingBill) {
          alert('No pending bills found');
          return;
      }
      setIsProcessing(true);
      setError('');

      try {
          // 1. Create order on backend
          const orderResponse = await fetch('/api/resident/accounting/payments/create-order', {
              method: 'POST',
              headers: {
                  'Content-Type': 'application/json',
                  'Authorization': `Bearer ${token}`
              },
              body: JSON.stringify({
                  billId: pendingBill.id,
                  amount: pendingBill.totalPaise - pendingBill.amountPaidPaise
              })
          });

          if (!orderResponse.ok) {
              throw new Error('Failed to initialize payment');
          }

          const orderData = await orderResponse.json();

          // 2. Open Razorpay Checkout
          const options = {
              key: orderData.keyId, 
              amount: orderData.amount,
              currency: orderData.currency,
              name: orderData.name,
              description: orderData.description,
              order_id: orderData.orderId,
              prefill: {
                  name: orderData.prefillName,
                  email: orderData.prefillEmail,
                  contact: orderData.prefillContact,
              },
              theme: {
                  color: '#2563EB',
              }
          };

          const rzp = new Razorpay(options);
          
          rzp.on('payment.failed', function (response: any){
              setError(`Payment failed: ${response.error.description}`);
          });

          rzp.open();
      } catch (err: any) {
          setError(err.message || 'An error occurred during payment');
      } finally {
          setIsProcessing(false);
      }
  };

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
      <div className="px-6 py-4 border-b border-[var(--color-neutral-200)] flex justify-between items-center bg-[var(--color-neutral-50)]">
        <h2 className="text-lg font-semibold text-[var(--color-neutral-900)]">My Dues</h2>
      </div>

      <div className="p-6 space-y-6">
        {error && (
          <div className="p-4 bg-red-50 text-red-800 border border-red-200 rounded-lg">
            {error}
          </div>
        )}

        <div className="bg-blue-50 border border-blue-200 p-6 rounded-xl flex items-center justify-between">
            <div>
                <h3 className="text-blue-800 font-medium mb-1">Total Outstanding Due</h3>
                <p className="text-3xl font-bold text-blue-900">₹{(totalDue / 100).toFixed(2)}</p>
            </div>
            <button 
                onClick={handlePayNow}
                disabled={totalDue <= 0 || isProcessing}
                className="bg-[var(--color-primary-600)] hover:bg-[var(--color-primary-700)] text-white font-medium py-3 px-6 rounded-lg transition-colors focus:ring-4 focus:ring-[var(--color-primary-100)] disabled:opacity-50 disabled:cursor-not-allowed shadow-md flex items-center space-x-2"
            >
                {isProcessing ? <span>Processing...</span> : <span>Pay Now</span>}
            </button>
        </div>

        {loading ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">Loading bills...</div>
        ) : bills.length === 0 ? (
          <div className="text-center text-[var(--color-neutral-500)] py-8">No bills found. You are all caught up!</div>
        ) : (
          <div className="overflow-x-auto">
            <h3 className="font-semibold text-[var(--color-neutral-900)] mb-4">Billing History</h3>
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                  <th className="pb-3 font-medium">Month</th>
                  <th className="pb-3 font-medium">Type</th>
                  <th className="pb-3 font-medium">Total</th>
                  <th className="pb-3 font-medium">Status</th>
                  <th className="pb-3 font-medium">Due Date</th>
                </tr>
              </thead>
              <tbody className="text-sm">
                {bills.map((bill) => (
                  <tr key={bill.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)]">
                    <td className="py-3 font-medium text-[var(--color-neutral-900)]">{new Date(bill.billingMonth).toLocaleDateString(undefined, { year: 'numeric', month: 'short' })}</td>
                    <td className="py-3 text-[var(--color-neutral-600)]">{bill.billType}</td>
                    <td className="py-3 text-[var(--color-neutral-900)]">₹{(bill.totalPaise / 100).toFixed(2)}</td>
                    <td className="py-3">
                      <span className={`px-2 py-1 text-xs font-medium rounded-full ${
                        bill.status === 'PAID' ? 'bg-green-100 text-green-700' :
                        bill.status === 'PENDING' ? 'bg-yellow-100 text-yellow-700' :
                        'bg-red-100 text-red-700'
                      }`}>
                        {bill.status}
                      </span>
                    </td>
                    <td className="py-3 text-[var(--color-neutral-600)]">{new Date(bill.dueDate).toLocaleDateString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
