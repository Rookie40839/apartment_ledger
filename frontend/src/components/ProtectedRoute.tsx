import React from 'react';
import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { homePath, isPlatformAdmin } from '../services/permissions';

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
    return <Navigate to={homePath(role)} replace />;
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

/**
 * The landing and sign-in pages for someone who is already signed in: straight to their dashboard.
 * Reopening the browser lands on "/" (or a bookmarked /login); the session is still there (the
 * refresh cookie lasts 7 days), so showing the sign-in buttons made people think they were signed out.
 */
export const SignedOutOnly: React.FC<{ children: React.ReactNode; platform?: boolean }> = ({ children, platform = false }) => {
  const { isAuthenticated, role, roles, loading } = useAuth();
  if (loading) {
    return <div className="flex h-screen items-center justify-center">Loading...</div>;
  }
  if (isAuthenticated) {
    // The platform team's address opens their page; anyone else still gets their own dashboard.
    return <Navigate to={platform && isPlatformAdmin(roles) ? '/admin/platform' : homePath(role)} replace />;
  }
  return <>{children}</>;
};
