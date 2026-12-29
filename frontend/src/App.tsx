import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { Landing } from './pages/Landing';
import { ProtectedRoute, RoleGate, SignedOutOnly } from './components/ProtectedRoute';
import { canManageCommunity, canWriteAccounts, isPlatformAdmin } from './services/permissions';
import { AuthLayout } from './layouts/AuthLayout';
import { AdminLayout } from './layouts/AdminLayout';
import { ResidentLayout } from './layouts/ResidentLayout';
import { Login } from './pages/auth/Login';
import { SocietyRegistration } from './pages/auth/SocietyRegistration';
import { AdminRegistration } from './pages/auth/AdminRegistration';
import { ResidentRegistration } from './pages/auth/ResidentRegistration';
import { ForgotPassword } from './pages/auth/ForgotPassword';
import { AccountStatus } from './pages/auth/AccountStatus';
import { Profile } from './pages/Profile';
import { BillDetail } from './pages/resident/BillDetail';
import { FlatManagement } from './pages/admin/FlatManagement';
import { InviteManagement } from './pages/admin/InviteManagement';
import { GenerateBills } from './pages/admin/GenerateBills';
import { ManageBills } from './pages/admin/ManageBills';
import { SocietyLedger } from './pages/admin/SocietyLedger';
import { MyDues } from './pages/resident/MyDues';
import { Expenses } from './pages/admin/Expenses';
import { RecordPayment } from './pages/admin/RecordPayment';
import { AccountingReports } from './pages/admin/AccountingReports';
import { AdminHelpdesk } from './pages/admin/AdminHelpdesk';
import { AdminDocuments } from './pages/admin/AdminDocuments';
import { ResidentComplaints } from './pages/resident/ResidentComplaints';
import { ResidentDocuments } from './pages/resident/ResidentDocuments';

import { AdminDashboard } from './pages/admin/AdminDashboard';
import { Community } from './pages/Community';
import { Notifications } from './pages/Notifications';
import { MoneyDesk } from './pages/admin/MoneyDesk';
import { Approvals } from './pages/admin/Approvals';
import { PlatformSocieties } from './pages/admin/PlatformSocieties';
import { AdminSettings } from './pages/admin/AdminSettings';
import { AdminAuditLog } from './pages/admin/AdminAuditLog';
import { ResidentDashboard } from './pages/resident/ResidentDashboard';

function App() {
  return (
    <BrowserRouter>
      <Routes>
        {/* Public Auth Routes */}
        <Route element={<AuthLayout />}>
          <Route path="/login" element={<SignedOutOnly><Login /></SignedOutOnly>} />
          <Route path="/platform/login" element={<SignedOutOnly platform><Login platform /></SignedOutOnly>} />
          <Route path="/register" element={<SocietyRegistration />} />
          <Route path="/register/admin" element={<AdminRegistration />} />
          <Route path="/register/resident" element={<ResidentRegistration />} />
          <Route path="/forgot-password" element={<ForgotPassword />} />
          <Route path="/account-status" element={<AccountStatus />} />
        </Route>

        {/* Admin Protected Routes */}
        <Route element={<ProtectedRoute allowedRoles={['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR']} />}>
          <Route element={<AdminLayout />}>
            <Route path="/admin/dashboard" element={<AdminDashboard />} />
            <Route element={<RoleGate allow={(role) => canManageCommunity(role)} />}>
              <Route path="/admin/flats" element={<FlatManagement />} />
              <Route path="/admin/invites" element={<InviteManagement />} />
              <Route path="/admin/approvals" element={<Approvals />} />
              <Route path="/admin/documents" element={<AdminDocuments />} />
            </Route>
            <Route element={<RoleGate allow={(role) => canWriteAccounts(role)} />}>
              <Route path="/admin/billing/generate" element={<GenerateBills />} />
              <Route path="/admin/accounting/payments/record" element={<RecordPayment />} />
            </Route>
            <Route element={<RoleGate allow={(_role, roles) => isPlatformAdmin(roles)} />}>
              <Route path="/admin/platform" element={<PlatformSocieties />} />
            </Route>
            <Route path="/admin/billing/manage" element={<ManageBills />} />
            <Route path="/admin/ledger" element={<SocietyLedger />} />
            <Route path="/admin/accounting/expenses" element={<Expenses />} />
            <Route path="/admin/accounting/reports" element={<AccountingReports />} />
            <Route path="/admin/community" element={<Community />} />
            <Route path="/admin/settings" element={<AdminSettings />} />
            <Route path="/admin/audit" element={<AdminAuditLog />} />
            <Route path="/admin/helpdesk" element={<AdminHelpdesk />} />
            <Route path="/admin/helpdesk/:complaintId" element={<AdminHelpdesk />} />
            <Route path="/admin/profile" element={<Profile />} />
            <Route path="/admin/accounting/adjustments" element={<MoneyDesk />} />
            <Route path="/admin/notifications" element={<Notifications />} />
          </Route>
        </Route>

        {/* Resident Protected Routes */}
        <Route element={<ProtectedRoute allowedRoles={['RESIDENT']} />}>
          <Route element={<ResidentLayout />}>
            <Route path="/dashboard" element={<ResidentDashboard />} />
            <Route path="/resident/dues" element={<MyDues />} />
            <Route path="/resident/dues/:billId" element={<BillDetail />} />
            <Route path="/resident/profile" element={<Profile />} />
            <Route path="/resident/documents" element={<ResidentDocuments />} />
            <Route path="/resident/complaints" element={<ResidentComplaints />} />
            <Route path="/resident/complaints/:complaintId" element={<ResidentComplaints />} />
            <Route path="/resident/community" element={<Community />} />
            <Route path="/resident/notifications" element={<Notifications />} />
          </Route>
        </Route>

        {/* Default fallback */}
        <Route path="/" element={<SignedOutOnly><Landing /></SignedOutOnly>} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  );
}

export default App;
