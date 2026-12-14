import { useEffect, useState } from 'react';
import api from '../services/api';

export interface AppConfig {
  smsVerificationRequired: boolean;
}

let cached: Promise<AppConfig> | null = null;

/** GET /app/config, once per page load. Null while loading. */
export const useAppConfig = (): AppConfig | null => {
  const [config, setConfig] = useState<AppConfig | null>(null);
  useEffect(() => {
    if (!cached) {
      cached = api
        .get<AppConfig>('/app/config')
        .then((r) => ({ smsVerificationRequired: !!r.data.smsVerificationRequired }))
        .catch((e) => {
          cached = null;
          throw e;
        });
    }
    let live = true;
    // If the config cannot be read, show the SMS step: the server enforces the rule anyway.
    cached.then((c) => live && setConfig(c)).catch(() => live && setConfig({ smsVerificationRequired: true }));
    return () => {
      live = false;
    };
  }, []);
  return config;
};
