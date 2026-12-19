import { useEffect, useState } from 'react';
import api from '../services/api';
import { useAuth } from '../contexts/AuthContext';

export interface Me {
  fullName?: string;
  email?: string;
  aptCode?: string | null;
  flatLabel?: string | null;
  societyName?: string | null;
  role?: string;
}

/** The signed-in person from GET /auth/me, or null until it loads (or when it fails). */
export const useMe = (): Me | null => {
  const { token } = useAuth();
  const [me, setMe] = useState<Me | null>(null);
  useEffect(() => {
    if (!token) return;
    let live = true;
    api.get<Me>('/auth/me').then((r) => { if (live) setMe(r.data); }).catch(() => {});
    return () => { live = false; };
  }, [token]);
  return me;
};
