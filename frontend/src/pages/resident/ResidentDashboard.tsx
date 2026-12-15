import React, { useState, useEffect } from 'react';
import api from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { Link } from 'react-router-dom';
import { dues, monthLabel } from '../../services/dues';
import { billSubmission, isPayable, type BillSubmission } from '../../services/utrPayment';

interface ResidentDashboardData {
  totalUnpaidAmount: number;
  pendingComplaints: number;
  upcomingMeetings: number;
  unreadNotices: number;
}

export const ResidentDashboard: React.FC = () => {
  const { token } = useAuth();
  const [data, setData] = useState<ResidentDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [submissions, setSubmissions] = useState<{ billId: string; month: string; state: BillSubmission }[]>([]);

  useEffect(() => {
    const fetchDashboardData = async () => {
      try {
        const response = await api.get('/dashboard/resident');
        setData(response.data);
      } catch (err) {
        console.error('Failed to fetch dashboard data', err);
        setError('Failed to load dashboard data. Please try again.');
      } finally {
        setLoading(false);
      }
    };

    // Only extra lines on the dues card: if this fails, the card still shows the total.
    const fetchSubmissions = async () => {
      try {
        const [bills, payments] = await Promise.all([dues.bills(), dues.payments()]);
        setSubmissions(bills.filter(isPayable).flatMap((b) => {
          const state = billSubmission(b.id, payments);
          return state ? [{ billId: b.id, month: monthLabel(b.billingMonth), state }] : [];
        }));
      } catch (err) {
        console.error('Failed to fetch submitted payments', err);
      }
    };

    if (token) {
      fetchDashboardData();
      fetchSubmissions();
    }
  }, [token]);

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-[var(--color-primary-600)]"></div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="bg-red-50 text-red-600 p-4 rounded-lg">
        {error}
      </div>
    );
  }

  const formatCurrency = (amount: number) => {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: 'INR',
      minimumFractionDigits: 2
    }).format(amount / 100);
  };

  const getGreeting = () => {
    const hour = new Date().getHours();
    if (hour < 12) return 'Good Morning';
    if (hour < 18) return 'Good Afternoon';
    return 'Good Evening';
  };

  return (
    <div className="space-y-6 max-w-7xl mx-auto">
      <div className="flex justify-between items-center bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)]">
        <div>
          <h1 className="text-2xl font-bold text-[var(--color-neutral-900)]">
            {getGreeting()}, Resident!
          </h1>
          <p className="text-[var(--color-neutral-500)] mt-1">Here is what is happening in your society today.</p>
        </div>
      </div>

      {/* KPI Cards */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
        
        {/* Dues Card */}
        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col relative overflow-hidden">
          <div className="absolute top-0 right-0 p-4 opacity-10">
            <svg xmlns="http://www.w3.org/2000/svg" className="h-16 w-16" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z" />
            </svg>
          </div>
          <div className="flex items-center justify-between mb-2 relative z-10">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Total Dues</h3>
          </div>
          <div className="mt-1 mb-4 relative z-10">
            <span className={`text-3xl font-bold ${data?.totalUnpaidAmount && data.totalUnpaidAmount > 0 ? 'text-[var(--color-error-600)]' : 'text-[var(--color-success-600)]'}`}>
              {formatCurrency(data?.totalUnpaidAmount || 0)}
            </span>
          </div>
          {submissions.length > 0 && (
            <ul className="relative z-10 mb-4 space-y-1 text-xs">
              {submissions.map(({ billId, month, state }) => (
                <li key={billId}>
                  {state.kind === 'submitted' ? (
                    <span className="text-[#6B5A1E]">{month}: Payment submitted</span>
                  ) : (
                    <span className="text-[var(--color-danger)]">
                      {month}: Rejected: {state.note}{' '}
                      <Link to={`/resident/dues/${billId}`} className="font-semibold underline">Submit again</Link>
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
          <div className="mt-auto relative z-10">
            {data?.totalUnpaidAmount && data.totalUnpaidAmount > 0 ? (
              <Link to="/resident/dues" className="block text-center w-full py-2 bg-[var(--color-primary-600)] text-white rounded-lg hover:bg-[var(--color-primary-700)] transition-colors font-medium text-sm">
                Pay Now
              </Link>
            ) : (
              <div className="text-center w-full py-2 bg-[var(--color-success-50)] text-[var(--color-success-700)] rounded-lg font-medium text-sm border border-[var(--color-success-200)]">
                All Cleared
              </div>
            )}
          </div>
        </div>

        {/* Complaints Card */}
        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col hover:border-[var(--color-warning-300)] transition-colors cursor-pointer" onClick={() => window.location.href = '/resident/complaints'}>
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Open Complaints</h3>
            <div className="p-2 bg-[var(--color-warning-50)] text-[var(--color-warning-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 20H5a2 2 0 01-2-2V6a2 2 0 012-2h10a2 2 0 012 2v1m2 13a2 2 0 01-2-2V7m2 13a2 2 0 002-2V9a2 2 0 00-2-2h-2m-4-3H9M7 16h6M7 8h6v4H7V8z" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-neutral-900)]">{data?.pendingComplaints || 0}</span>
          </div>
        </div>

        {/* Notices Card */}
        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col hover:border-[var(--color-primary-300)] transition-colors cursor-pointer" onClick={() => window.location.href = '/resident/notices'}>
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Unread Notices</h3>
            <div className="p-2 bg-[var(--color-primary-50)] text-[var(--color-primary-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M11 5.882V19.24a1.76 1.76 0 01-3.417.592l-2.147-6.15M18 13a3 3 0 100-6M5.436 13.683A4.001 4.001 0 017 6h1.832c4.1 0 7.625-1.234 9.168-3v14c-1.543-1.766-5.067-3-9.168-3H7a3.988 3.988 0 01-1.564-.317z" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-neutral-900)]">{data?.unreadNotices || 0}</span>
          </div>
        </div>

        {/* Meetings Card */}
        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col">
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Upcoming Meetings</h3>
            <div className="p-2 bg-[var(--color-accent-50)] text-[var(--color-accent-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0zm6 3a2 2 0 11-4 0 2 2 0 014 0zM7 10a2 2 0 11-4 0 2 2 0 014 0z" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-neutral-900)]">{data?.upcomingMeetings || 0}</span>
          </div>
        </div>
      </div>

      {/* Quick Actions Grid */}
      <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)]">
        <h3 className="text-lg font-bold text-[var(--color-neutral-900)] mb-4">Quick Actions</h3>
        <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
          <Link to="/resident/dues" className="flex flex-col items-center justify-center p-4 rounded-xl border border-[var(--color-neutral-200)] hover:border-[var(--color-primary-500)] hover:bg-[var(--color-primary-50)] transition-all">
            <div className="w-12 h-12 bg-[var(--color-primary-100)] text-[var(--color-primary-600)] rounded-full flex items-center justify-center mb-3">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z" />
              </svg>
            </div>
            <span className="text-sm font-medium text-[var(--color-neutral-700)]">Pay Dues</span>
          </Link>
          
          <Link to="/resident/complaints" className="flex flex-col items-center justify-center p-4 rounded-xl border border-[var(--color-neutral-200)] hover:border-[var(--color-warning-500)] hover:bg-[var(--color-warning-50)] transition-all">
            <div className="w-12 h-12 bg-[var(--color-warning-100)] text-[var(--color-warning-600)] rounded-full flex items-center justify-center mb-3">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z" />
              </svg>
            </div>
            <span className="text-sm font-medium text-[var(--color-neutral-700)]">Helpdesk</span>
          </Link>
          
          <Link to="/resident/documents" className="flex flex-col items-center justify-center p-4 rounded-xl border border-[var(--color-neutral-200)] hover:border-[var(--color-accent-500)] hover:bg-[var(--color-accent-50)] transition-all">
            <div className="w-12 h-12 bg-[var(--color-accent-100)] text-[var(--color-accent-600)] rounded-full flex items-center justify-center mb-3">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
              </svg>
            </div>
            <span className="text-sm font-medium text-[var(--color-neutral-700)]">Documents</span>
          </Link>

          <Link to="/resident/notices" className="flex flex-col items-center justify-center p-4 rounded-xl border border-[var(--color-neutral-200)] hover:border-[var(--color-neutral-500)] hover:bg-[var(--color-neutral-50)] transition-all">
            <div className="w-12 h-12 bg-[var(--color-neutral-100)] text-[var(--color-neutral-600)] rounded-full flex items-center justify-center mb-3">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 20H5a2 2 0 01-2-2V6a2 2 0 012-2h10a2 2 0 012 2v1m2 13a2 2 0 01-2-2V7m2 13a2 2 0 002-2V9a2 2 0 00-2-2h-2m-4-3H9M7 16h6M7 8h6v4H7V8z" />
              </svg>
            </div>
            <span className="text-sm font-medium text-[var(--color-neutral-700)]">Notice Board</span>
          </Link>
        </div>
      </div>
    </div>
  );
};
