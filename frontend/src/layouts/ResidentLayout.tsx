import React from 'react';
import { AppShell } from '../components/AppShell';
import { residentNav, residentTabs } from '../services/navItems';

export const ResidentLayout: React.FC = () => <AppShell nav={residentNav} tabs={residentTabs} badge={(me) => me?.aptCode} />;
