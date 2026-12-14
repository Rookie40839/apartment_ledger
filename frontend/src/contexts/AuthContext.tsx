import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import axios from 'axios';
import {
  getAccessToken,
  LEGACY_STORAGE_KEYS,
  refreshSession,
  setAccessToken,
  setOnSessionExpired,
  type TokenResponse,
} from '../services/api';

interface AuthState {
  isAuthenticated: boolean;
  role: string | null;
  userType: string | null;
  societyId: string | null;
  flatId: string | null;
  /** Every role in the access token, e.g. ["SUPER_ADMIN", "PLATFORM_ADMIN"]. */
  roles: string[];
  token: string | null;
  loading: boolean;
  /** Shown on the login page after a sign-out that has something to say (for example an account deletion). */
  signOutMessage?: string;
}

interface AuthContextType extends AuthState {
  login: (tokens: TokenResponse) => void;
  logout: (message?: string) => void;
}

const signedOut: AuthState = {
  isAuthenticated: false,
  role: null,
  userType: null,
  societyId: null,
  flatId: null,
  roles: [],
  token: null,
  loading: false,
};

interface Claims {
  flat_id?: string;
  roles?: string[];
}

/** The access token's claims we use for display only (the server checks the token itself). */
const claimsOf = (jwt: string): Claims => {
  try {
    const payload = jwt.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    return JSON.parse(atob(payload)) as Claims;
  } catch {
    return {};
  }
};

const stateFrom = (t: TokenResponse): AuthState => {
  const claims = claimsOf(t.accessToken);
  return {
  isAuthenticated: true,
  role: t.role,
  userType: t.userType,
  societyId: t.societyId,
  flatId: claims.flat_id ?? null,
  roles: Array.isArray(claims.roles) ? claims.roles : [t.role],
  token: t.accessToken,
  loading: false,
  };
};

/**
 * Logout needs a valid access token. Plain axios (not the api client) so a failed call cannot
 * sign the user back in through the retry path; on 401 it renews once and tries again.
 */
const serverLogout = async () => {
  const call = (token: string | null) =>
    axios.post('/api/v1/auth/logout', {}, {
      headers: { 'X-Client': 'web', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    });
  try {
    await call(getAccessToken());
  } catch (e) {
    if (axios.isAxiosError(e) && e.response?.status === 401) {
      try {
        const t = await refreshSession();
        await call(t.accessToken);
      } catch {
        // No session left to end.
      }
    }
  }
};

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [authState, setAuthState] = useState<AuthState>({ ...signedOut, loading: true });

  const clear = useCallback(() => {
    setAccessToken(null);
    setAuthState(signedOut);
  }, []);

  useEffect(() => {
    // WB1: tokens are never kept in browser storage any more; drop what older builds left behind.
    LEGACY_STORAGE_KEYS.forEach((k) => localStorage.removeItem(k));
    setOnSessionExpired(clear);

    // A page load has no access token: ask for one with the refresh cookie, if there is one.
    let cancelled = false;
    refreshSession()
      .then((t) => {
        if (!cancelled) setAuthState(stateFrom(t));
      })
      .catch(() => {
        if (!cancelled) setAuthState(signedOut);
      });
    return () => {
      cancelled = true;
    };
  }, [clear]);

  const login = (tokens: TokenResponse) => {
    setAccessToken(tokens.accessToken);
    setAuthState(stateFrom(tokens));
  };

  const logout = (message?: string) => {
    setAuthState({ ...signedOut, signOutMessage: message });
    // The server reads the refresh token from the cookie, revokes it and clears the cookie.
    serverLogout().finally(() => setAccessToken(null));
  };

  return <AuthContext.Provider value={{ ...authState, login, logout }}>{children}</AuthContext.Provider>;
};

// eslint-disable-next-line react-refresh/only-export-components
export const useAuth = () => {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
