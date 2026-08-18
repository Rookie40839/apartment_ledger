import React from 'react';
import { Outlet, Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { AdBanner } from '../components/AdBanner';

export const AdminLayout: React.FC = () => {
  const { logout, role } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  return (
    <div className="min-h-screen bg-[var(--color-neutral-50)] flex">
      {/* Sidebar Navigation */}
      <aside className="w-64 bg-[var(--color-primary-900)] text-white flex flex-col">
        <div className="p-4 flex items-center gap-3 border-b border-[var(--color-primary-800)]">
          <div className="w-8 h-8 rounded-lg bg-gradient-to-tr from-[var(--color-accent-500)] to-[var(--color-accent-400)] flex items-center justify-center shadow-lg">
            <span className="font-bold text-white text-sm">AL</span>
          </div>
          <div>
            <h1 className="font-bold tracking-wide">Admin Portal</h1>
            <p className="text-xs text-[var(--color-primary-300)]">{role}</p>
          </div>
        </div>
        
        <nav className="flex-1 p-4 space-y-1 overflow-y-auto">
          <Link to="/admin/dashboard" className="flex items-center px-3 py-2 bg-[var(--color-primary-800)] text-white rounded-lg transition-colors">
            <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6" />
            </svg>
            Dashboard
          </Link>
          {/* Phase 2 Links would go here: Billing, Expenses, Helpdesk, Settings */}
          <div className="px-3 py-2 text-[var(--color-primary-300)] opacity-50 cursor-not-allowed flex items-center">
             <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 7h6m0 10v-3m-3 3h.01M9 17h.01M9 14h.01M12 14h.01M15 11h.01M12 11h.01M9 11h.01M7 21h10a2 2 0 002-2V5a2 2 0 00-2-2H7a2 2 0 00-2 2v14a2 2 0 002 2z" />
            </svg>
            Billing (Phase 2)
          </div>
        </nav>

        <div className="p-4 border-t border-[var(--color-primary-800)]">
          <button 
            onClick={handleLogout}
            className="flex items-center w-full px-3 py-2 text-[var(--color-primary-200)] hover:text-white hover:bg-[var(--color-primary-800)] rounded-lg transition-colors"
          >
            <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M17 16l4-4m0 0l-4-4m4 4H7m6 4v1a3 3 0 01-3 3H6a3 3 0 01-3-3V7a3 3 0 013-3h4a3 3 0 013 3v1" />
            </svg>
            Sign Out
          </button>
        </div>
      </aside>

      {/* Main Content */}
      <main className="flex-1 flex flex-col min-w-0 overflow-hidden">
        {/* Top Header */}
        <header className="h-16 bg-white border-b border-[var(--color-neutral-200)] flex items-center justify-end px-6 shrink-0">
          <div className="flex items-center gap-4">
            <button className="text-[var(--color-neutral-400)] hover:text-[var(--color-primary-600)] transition-colors">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9" />
              </svg>
            </button>
            <div className="w-8 h-8 rounded-full bg-[var(--color-primary-100)] text-[var(--color-primary-700)] flex items-center justify-center font-bold text-sm">
              AD
            </div>
          </div>
        </header>

        {/* Scrollable Content Area */}
        <div className="flex-1 overflow-auto p-6">
          <AdBanner />
          <Outlet />
          <AdBanner />
        </div>
      </main>
    </div>
  );
};
