import React from 'react';
import { Outlet, NavLink, useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { AdBanner } from '../components/AdBanner';
import { NotificationBell } from '../components/NotificationBell';

export const ResidentLayout: React.FC = () => {
  const { logout } = useAuth();
  const navigate = useNavigate();

  // See AdminLayout.tsx — same hardcoded-active-link bug fixed the same way.
  const navLinkClass = ({ isActive }: { isActive: boolean }) =>
    `flex items-center px-3 py-2 rounded-lg transition-colors ${
      isActive
        ? 'bg-[var(--color-primary-50)] text-[var(--color-primary-700)] font-medium'
        : 'text-[var(--color-neutral-600)] hover:text-[var(--color-primary-700)] hover:bg-[var(--color-primary-50)]'
    }`;

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  return (
    <div className="min-h-screen bg-[var(--color-neutral-50)] flex">
      {/* Sidebar Navigation */}
      <aside className="w-64 bg-white border-r border-[var(--color-neutral-200)] flex flex-col">
        <div className="p-4 flex items-center gap-3 border-b border-[var(--color-neutral-200)]">
          <div className="w-8 h-8 rounded-lg bg-gradient-to-tr from-[var(--color-primary-600)] to-[var(--color-primary-400)] flex items-center justify-center shadow-md">
            <span className="font-bold text-white text-sm">AL</span>
          </div>
          <div>
            <h1 className="font-bold text-[var(--color-neutral-900)] tracking-wide">ApartmentLedger</h1>
          </div>
        </div>
        
        <nav className="flex-1 p-4 space-y-1 overflow-y-auto">
          <NavLink to="/dashboard" className={navLinkClass}>
            <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6" />
            </svg>
            My Home
          </NavLink>
          <NavLink to="/resident/dues" className={navLinkClass}>
             <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z" />
            </svg>
            My Dues
          </NavLink>
          <NavLink to="/resident/complaints" className={navLinkClass}>
             <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M18.364 5.636l-3.536 3.536m0 5.656l3.536 3.536M9.172 9.172L5.636 5.636m3.536 9.192l-3.536 3.536M21 12a9 9 0 11-18 0 9 9 0 0118 0zm-5 0a4 4 0 11-8 0 4 4 0 018 0z" />
            </svg>
            Complaints
          </NavLink>
          <NavLink to="/resident/documents" className={navLinkClass}>
             <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
            </svg>
            Documents
          </NavLink>
          <NavLink to="/resident/community" className={navLinkClass}>
             <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M11 5.882V19.24a1.76 1.76 0 01-3.417.592l-2.147-6.15M18 13a3 3 0 100-6M5.436 13.683A4.001 4.001 0 017 6h1.832c4.1 0 7.625-1.234 9.168-3v14c-1.543-1.766-5.067-3-9.168-3H7a3.988 3.988 0 01-1.564-.317z" />
            </svg>
            Community
          </NavLink>
          <NavLink to="/resident/notifications" className={navLinkClass}>
            <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor" aria-hidden="true">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9" />
            </svg>
            Notifications
          </NavLink>
          <NavLink to="/resident/profile" className={navLinkClass}>
            <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5 mr-3 opacity-80" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z" />
            </svg>
            My Profile
          </NavLink>
        </nav>

        <div className="p-4 border-t border-[var(--color-neutral-200)]">
          <button 
            onClick={handleLogout}
            className="flex items-center w-full px-3 py-2 text-[var(--color-neutral-600)] hover:text-red-600 hover:bg-red-50 rounded-lg transition-colors"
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
        <header className="h-16 bg-white border-b border-[var(--color-neutral-200)] flex items-center justify-end px-6 shrink-0 shadow-sm z-10">
          <div className="flex items-center gap-4">
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-md text-sm font-medium bg-[var(--color-accent-100)] text-[var(--color-accent-800)] font-mono border border-[var(--color-accent-200)] shadow-sm">
              APT: GRE0001
            </span>
            <NotificationBell />
            <div className="w-9 h-9 rounded-full bg-[var(--color-primary-100)] text-[var(--color-primary-700)] flex items-center justify-center font-bold text-sm border-2 border-[var(--color-primary-200)]">
              RE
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
