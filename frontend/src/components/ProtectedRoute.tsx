import React from 'react';
import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';

interface ProtectedRouteProps {
  allowedRoles?: string[];
}

export const ProtectedRoute: React.FC<ProtectedRouteProps> = ({ allowedRoles }) => {
  const { isAuthenticated, role, loading, signOutMessage } = useAuth();

  if (loading) {
    return <div className="flex h-screen items-center justify-center">Loading...</div>;
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={signOutMessage ? { message: signOutMessage } : undefined} />;
  }

  if (allowedRoles && role && !allowedRoles.includes(role)) {
    // If user doesn't have permission, redirect to their default dashboard
    if (role === 'RESIDENT') {
      return <Navigate to="/dashboard" replace />;
    } else {
      return <Navigate to="/admin/dashboard" replace />;
    }
  }

  return <Outlet />;
};

/**
 * WB3: inside the admin area, a page some staff roles may not use (see services/permissions.ts).
 * Typing its URL sends them to the dashboard instead of a page whose buttons the server refuses.
 */
export const RoleGate: React.FC<{ allow: (role: string | null, roles: string[]) => boolean }> = ({ allow }) => {
  const { role, roles } = useAuth();
  return allow(role, roles) ? <Outlet /> : <Navigate to="/admin/dashboard" replace />;
};
