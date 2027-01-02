import React from 'react';
import { useAuth } from '../contexts/AuthContext';
import { AppShell } from '../components/AppShell';
import { adminNav, adminTabs } from '../services/navItems';

export const AdminLayout: React.FC = () => {
  const { role, roles } = useAuth();
  const nav = adminNav(role, roles);
  const roleLabel = (role ?? '').replace('_', ' ');
  return <AppShell nav={nav} tabs={adminTabs(role, nav)} badge={() => `${roleLabel}${role === 'AUDITOR' ? ' · READ ONLY' : ''}`} />;
};
