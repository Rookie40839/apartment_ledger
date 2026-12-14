/**
 * Turns a failed API call into text safe to show a user, the way the mobile app's ApiError does.
 * Kept free of axios imports so it can be unit-tested with plain objects.
 */

export const ACCOUNT_PENDING_APPROVAL = 'ACCOUNT_PENDING_APPROVAL';
export const ACCOUNT_REJECTED = 'ACCOUNT_REJECTED';

interface ErrorLike {
  response?: { status?: number; data?: unknown };
  code?: string;
  message?: string;
}

const asErrorLike = (err: unknown): ErrorLike => (typeof err === 'object' && err !== null ? (err as ErrorLike) : {});

/** HTTP status of a failed call, if the server answered. */
export const apiStatus = (err: unknown): number | undefined => asErrorLike(err).response?.status;

/** The server's machine-readable reason (for example ACCOUNT_PENDING_APPROVAL), if it sent one. */
export const apiCode = (err: unknown): string | undefined => {
  const data = asErrorLike(err).response?.data;
  if (data && typeof data === 'object') {
    const code = (data as Record<string, unknown>).code;
    if (typeof code === 'string' && code.length > 0) return code;
  }
  return undefined;
};

export const isAccountStatusCode = (code: string | undefined): boolean =>
  code === ACCOUNT_PENDING_APPROVAL || code === ACCOUNT_REJECTED;

/** A message for the user: the server's own words when it gave some, else one chosen by status. */
export const apiMessage = (err: unknown, fallback = 'Something went wrong. Please try again.'): string => {
  const e = asErrorLike(err);
  const data = e.response?.data;
  if (data && typeof data === 'object') {
    const d = data as Record<string, unknown>;
    const errors = d.errors;
    if (errors && typeof errors === 'object') {
      const first = Object.values(errors as Record<string, unknown>)[0];
      if (first !== undefined && first !== null) return String(first);
    }
    if (typeof d.message === 'string' && d.message.length > 0) return d.message;
  }
  const status = e.response?.status;
  if (status === undefined) {
    if (e.code === 'ERR_NETWORK') return "Can't reach the server. Check your internet connection.";
    return fallback;
  }
  if (status === 401) return 'Please sign in again.';
  if (status === 403) return "You don't have permission to do that.";
  if (status === 429) return 'Too many attempts. Please wait a few minutes.';
  if (status >= 500) return 'The server had a problem. Please try again.';
  return fallback;
};
