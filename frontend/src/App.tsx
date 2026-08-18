import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { ProtectedRoute } from './components/ProtectedRoute';
import { AuthLayout } from './layouts/AuthLayout';
import { AdminLayout } from './layouts/AdminLayout';
import { ResidentLayout } from './layouts/ResidentLayout';
import { Login } from './pages/auth/Login';
import { SocietyRegistration } from './pages/auth/SocietyRegistration';
import { AdminRegistration } from './pages/auth/AdminRegistration';
import { ResidentRegistration } from './pages/auth/ResidentRegistration';

const AdminDashboard = () => (
  <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-8">
    <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-4">Welcome to the Admin Dashboard</h2>
    <p className="text-[var(--color-neutral-600)]">Phase 1 Infrastructure is complete. Proceed to Phase 2 for Billing and Financials.</p>
  </div>
);

const ResidentDashboard = () => (
  <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-8">
    <h2 className="text-2xl font-bold text-[var(--color-neutral-900)] mb-4">Welcome Home</h2>
    <p className="text-[var(--color-neutral-600)]">Phase 1 Infrastructure is complete. Proceed to Phase 2 to view your bills.</p>
  </div>
);

function App() {
  return (
    <BrowserRouter>
      <Routes>
        {/* Public Auth Routes */}
        <Route element={<AuthLayout />}>
          <Route path="/login" element={<Login />} />
          <Route path="/register" element={<SocietyRegistration />} />
          <Route path="/register/admin" element={<AdminRegistration />} />
          <Route path="/register/resident" element={<ResidentRegistration />} />
        </Route>

        {/* Admin Protected Routes */}
        <Route element={<ProtectedRoute allowedRoles={['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR']} />}>
          <Route element={<AdminLayout />}>
            <Route path="/admin/dashboard" element={<AdminDashboard />} />
            {/* Other admin routes will go here */}
          </Route>
        </Route>

        {/* Resident Protected Routes */}
        <Route element={<ProtectedRoute allowedRoles={['RESIDENT']} />}>
          <Route element={<ResidentLayout />}>
            <Route path="/dashboard" element={<ResidentDashboard />} />
            {/* Other resident routes will go here */}
          </Route>
        </Route>

        {/* Default fallback */}
        <Route path="/" element={<Navigate to="/login" replace />} />
      </Routes>
    </BrowserRouter>
  );
}

export default App;
