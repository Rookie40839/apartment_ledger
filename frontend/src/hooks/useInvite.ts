import { useEffect, useState } from 'react';
import api from '../services/api';
import { apiMessage } from '../services/errors';

/** The server's InviteInfoResponse. Its endpoint has no declared response type, so it is not in api/types. */
export interface InviteInfo {
  societyName: string | null;
  flatNumber: string | null;
  role: string;
  maskedEmail: string;
}

/** W6: what a registration link is for, with the invited address masked. The form shows that address and cannot change it. */
export function useInvite(token: string): { invite: InviteInfo | null; inviteError: string } {
  const [invite, setInvite] = useState<InviteInfo | null>(null);
  const [inviteError, setInviteError] = useState('');
  useEffect(() => {
    if (!token) return;
    let live = true;
    api.get<InviteInfo>(`/invite/${encodeURIComponent(token)}/info`)
      .then((res) => { if (live) setInvite(res.data); })
      .catch((e) => { if (live) setInviteError(apiMessage(e, 'Could not open this invite.')); });
    return () => { live = false; };
  }, [token]);
  return { invite, inviteError };
}
