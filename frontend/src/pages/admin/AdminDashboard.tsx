import React, { useState, useEffect } from 'react';
import api from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { Link } from 'react-router-dom';
import { TO_CONFIRM_ROUTE } from '../../services/notificationLinks';
import type { PaymentDetails } from '../../services/paymentDetails';
import { canEditPaymentDetails } from '../../services/permissions';
import {
  BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer, LineChart, Line, Legend
} from 'recharts';

interface AdminDashboardData {
  totalFlats: number;
  activeResidents: number;
  openComplaints: number;
  totalOverdueAmount: number;
  pendingApprovalCount: number;
  submittedPayments?: number;
}

export const AdminDashboard: React.FC = () => {
  const { token, role } = useAuth();
  const [data, setData] = useState<AdminDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [noPaymentDetails, setNoPaymentDetails] = useState(false);

  // Mock data for charts since backend doesn't provide these yet
  const mockCollectionData = [
    { name: 'Jan', expected: 4000, collected: 2400 },
    { name: 'Feb', expected: 3000, collected: 1398 },
    { name: 'Mar', expected: 2000, collected: 9800 },
    { name: 'Apr', expected: 2780, collected: 3908 },
    { name: 'May', expected: 1890, collected: 4800 },
    { name: 'Jun', expected: 2390, collected: 3800 },
    { name: 'Jul', expected: 3490, collected: 4300 },
  ];

  const mockExpenseData = [
    { name: 'Jan', amount: 2400 },
    { name: 'Feb', amount: 1398 },
    { name: 'Mar', amount: 9800 },
    { name: 'Apr', amount: 3908 },
    { name: 'May', amount: 4800 },
    { name: 'Jun', amount: 3800 },
    { name: 'Jul', amount: 4300 },
  ];

  useEffect(() => {
    const fetchDashboardData = async () => {
      try {
        const response = await api.get('/dashboard/admin');
        setData(response.data);
      } catch (err) {
        console.error('Failed to fetch dashboard data', err);
        setError('Failed to load dashboard data. Please try again.');
      } finally {
        setLoading(false);
      }
    };

    // Only a reminder: if this fails, the dashboard still works.
    const fetchPaymentDetails = async () => {
      try {
        const { data } = await api.get<PaymentDetails>('/admin/settings/payment-details');
        setNoPaymentDetails(data.configured === false);
      } catch (err) {
        console.error('Failed to fetch payment details', err);
      }
    };

    if (token) {
      fetchDashboardData();
      fetchPaymentDetails();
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

  return (
    <div className="space-y-6 max-w-7xl mx-auto">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-2xl font-bold text-[var(--color-neutral-900)]">Admin Dashboard</h1>
          <p className="text-[var(--color-neutral-500)]">Overview of society operations and financials</p>
        </div>
        <div className="flex gap-3">
          <Link to="/admin/billing/generate" className="px-4 py-2 bg-[var(--color-primary-600)] text-white rounded-lg hover:bg-[var(--color-primary-700)] transition-colors font-medium text-sm flex items-center">
             <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4 mr-2" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 6v6m0 0v6m0-6h6m-6 0H6" />
            </svg>
            Generate Bills
          </Link>
        </div>
      </div>

      {noPaymentDetails && (
        <div className="bg-[var(--color-warning-soft)] border border-[var(--color-warning)] text-[#6B5A1E] rounded-xl p-4 flex flex-wrap items-center justify-between gap-3" role="status">
          <span>Residents cannot pay yet: your society has no UPI ID or bank account saved.</span>
          {canEditPaymentDetails(role) ? (
            <Link to="/admin/settings" className="font-semibold underline">Add payment details</Link>
          ) : (
            <span className="text-sm">Ask an admin to add one in Settings.</span>
          )}
        </div>
      )}

      {/* KPI Cards */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5 gap-6">
        <Link to={TO_CONFIRM_ROUTE} className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col hover:border-[var(--color-primary-300)] transition-colors">
          <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider mb-4">Payments to confirm</h3>
          <span className="mt-auto text-3xl font-bold text-[var(--color-neutral-900)]">{data?.submittedPayments || 0}</span>
        </Link>

        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col">
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Total Flats</h3>
            <div className="p-2 bg-[var(--color-primary-50)] text-[var(--color-primary-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5m-4 0h4" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-neutral-900)]">{data?.totalFlats || 0}</span>
          </div>
        </div>

        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col">
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Active Residents</h3>
            <div className="p-2 bg-[var(--color-accent-50)] text-[var(--color-accent-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0zm6 3a2 2 0 11-4 0 2 2 0 014 0zM7 10a2 2 0 11-4 0 2 2 0 014 0z" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-neutral-900)]">{data?.activeResidents || 0}</span>
          </div>
        </div>

        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col cursor-pointer hover:border-[var(--color-error-300)] transition-colors" onClick={() => window.location.href = '/admin/billing/manage'}>
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Total Overdue</h3>
            <div className="p-2 bg-[var(--color-error-50)] text-[var(--color-error-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 8v4m0 4h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-error-600)]">
              {formatCurrency(data?.totalOverdueAmount || 0)}
            </span>
          </div>
        </div>

        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)] flex flex-col cursor-pointer hover:border-[var(--color-warning-300)] transition-colors" onClick={() => window.location.href = '/admin/helpdesk'}>
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-sm font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Open Complaints</h3>
            <div className="p-2 bg-[var(--color-warning-50)] text-[var(--color-warning-600)] rounded-lg">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 20H5a2 2 0 01-2-2V6a2 2 0 012-2h10a2 2 0 012 2v1m2 13a2 2 0 01-2-2V7m2 13a2 2 0 002-2V9a2 2 0 00-2-2h-2m-4-3H9M7 16h6M7 8h6v4H7V8z" />
              </svg>
            </div>
          </div>
          <div className="mt-auto">
            <span className="text-3xl font-bold text-[var(--color-neutral-900)]">{data?.openComplaints || 0}</span>
          </div>
        </div>
      </div>

      {/* Pending Approvals Alert */}
      {data?.pendingApprovalCount ? (
        <div className="bg-[var(--color-warning-50)] border border-[var(--color-warning-200)] rounded-xl p-4 flex items-center justify-between">
          <div className="flex items-center text-[var(--color-warning-800)]">
            <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6 mr-3" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9" />
            </svg>
            <span>You have <strong>{data.pendingApprovalCount}</strong> pending resident registrations requiring approval.</span>
          </div>
          <Link to="/admin/invites" className="px-4 py-2 bg-white border border-[var(--color-warning-300)] text-[var(--color-warning-800)] rounded-lg hover:bg-[var(--color-warning-100)] text-sm font-medium transition-colors">
            Review Now
          </Link>
        </div>
      ) : null}

      {/* Charts Area */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Collections Chart */}
        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)]">
          <h3 className="text-lg font-bold text-[var(--color-neutral-900)] mb-6">Collections Trend (Mock)</h3>
          <div className="h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={mockCollectionData} margin={{ top: 5, right: 30, left: 20, bottom: 5 }}>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="var(--color-neutral-200)" />
                <XAxis dataKey="name" axisLine={false} tickLine={false} tick={{fill: 'var(--color-neutral-500)'}} />
                <YAxis axisLine={false} tickLine={false} tick={{fill: 'var(--color-neutral-500)'}} tickFormatter={(value) => `₹${value}`} />
                <Tooltip 
                  formatter={(value: any) => `₹${value}`}
                  contentStyle={{borderRadius: '8px', border: '1px solid var(--color-neutral-200)'}}
                />
                <Legend />
                <Bar dataKey="expected" name="Expected" fill="var(--color-primary-200)" radius={[4, 4, 0, 0]} />
                <Bar dataKey="collected" name="Collected" fill="var(--color-primary-600)" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>

        {/* Expenses Chart */}
        <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)]">
          <h3 className="text-lg font-bold text-[var(--color-neutral-900)] mb-6">Expense Trend (Mock)</h3>
          <div className="h-72">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={mockExpenseData} margin={{ top: 5, right: 30, left: 20, bottom: 5 }}>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="var(--color-neutral-200)" />
                <XAxis dataKey="name" axisLine={false} tickLine={false} tick={{fill: 'var(--color-neutral-500)'}} />
                <YAxis axisLine={false} tickLine={false} tick={{fill: 'var(--color-neutral-500)'}} tickFormatter={(value) => `₹${value}`} />
                <Tooltip 
                  formatter={(value: any) => `₹${value}`}
                  contentStyle={{borderRadius: '8px', border: '1px solid var(--color-neutral-200)'}}
                />
                <Legend />
                <Line type="monotone" dataKey="amount" name="Amount" stroke="var(--color-error-500)" strokeWidth={3} dot={{r: 4, strokeWidth: 2}} activeDot={{r: 6}} />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>
      
    </div>
  );
};
