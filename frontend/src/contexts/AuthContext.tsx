import React, { createContext, useContext, useState, useEffect } from 'react';
import api from '../services/api';

interface AuthState {
  isAuthenticated: boolean;
  role: string | null;
  userType: string | null;
  societyId: string | null;
  flatId: string | null;
  token: string | null;
  loading: boolean;
}

interface AuthContextType extends AuthState {
  login: (tokens: { accessToken: string, refreshToken: string, role: string, userType: string, societyId: string, flatId?: string }) => void;
  logout: () => void;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [authState, setAuthState] = useState<AuthState>({
    isAuthenticated: false,
    role: null,
    userType: null,
    societyId: null,
    flatId: null,
    token: null,
    loading: true,
  });

  useEffect(() => {
    const token = localStorage.getItem('accessToken');
    const role = localStorage.getItem('role');
    const userType = localStorage.getItem('userType');
    const societyId = localStorage.getItem('societyId');
    const flatId = localStorage.getItem('flatId');
    
    if (token) {
      setAuthState({
        isAuthenticated: true,
        role,
        userType,
        societyId,
        flatId,
        token,
        loading: false,
      });
    } else {
      setAuthState(prev => ({ ...prev, loading: false }));
    }
  }, []);

  const login = (tokens: { accessToken: string, refreshToken: string, role: string, userType: string, societyId: string, flatId?: string }) => {
    localStorage.setItem('accessToken', tokens.accessToken);
    localStorage.setItem('refreshToken', tokens.refreshToken);
    localStorage.setItem('role', tokens.role);
    localStorage.setItem('userType', tokens.userType);
    localStorage.setItem('societyId', tokens.societyId);
    if (tokens.flatId) {
      localStorage.setItem('flatId', tokens.flatId);
    }

    setAuthState({
      isAuthenticated: true,
      role: tokens.role,
      userType: tokens.userType,
      societyId: tokens.societyId,
      flatId: tokens.flatId || null,
      token: tokens.accessToken,
      loading: false,
    });
  };

  const logout = () => {
    const refreshToken = localStorage.getItem('refreshToken');
    if (refreshToken) {
      // Best effort logout API call
      api.post('/auth/logout', { refreshToken }).catch(() => {});
    }
    localStorage.removeItem('accessToken');
    localStorage.removeItem('refreshToken');
    localStorage.removeItem('role');
    localStorage.removeItem('userType');
    localStorage.removeItem('societyId');
    localStorage.removeItem('flatId');
    
    setAuthState({
      isAuthenticated: false,
      role: null,
      userType: null,
      societyId: null,
      flatId: null,
      token: null,
      loading: false,
    });
  };

  return (
    <AuthContext.Provider value={{ ...authState, login, logout }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
