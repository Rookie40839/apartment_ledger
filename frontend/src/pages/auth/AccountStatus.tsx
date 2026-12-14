import React from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ACCOUNT_REJECTED } from '../../services/errors';

/** FT5: shown when sign-in is refused because the account waits for approval or was rejected. */
export const AccountStatus: React.FC = () => {
  const [params] = useSearchParams();
  const rejected = params.get('code') === ACCOUNT_REJECTED;
  const title = rejected ? 'Registration rejected' : 'Waiting for approval';
  const body = rejected
    ? 'Your registration was not approved. The reason was emailed to you. If you think this is a mistake, contact your society office.'
    : 'Your account is waiting for approval because the location check did not pass. We will email you when it is approved; you can sign in after that.';

  return (
    <div className="text-center animate-in fade-in slide-in-from-bottom-4 duration-500 space-y-4">
      <div className={`mx-auto w-16 h-16 rounded-full flex items-center justify-center ${rejected ? 'bg-red-100 text-red-600' : 'bg-yellow-100 text-yellow-700'}`}>
        <svg className="w-8 h-8" fill="none" viewBox="0 0 24 24" stroke="currentColor" aria-hidden="true">
          {rejected ? (
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M18.364 5.636L5.636 18.364M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
          ) : (
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
          )}
        </svg>
      </div>
      <h2 className="text-2xl font-bold text-[var(--color-neutral-900)]">{title}</h2>
      <p className="text-[var(--color-neutral-600)]">{body}</p>
      <Link
        to="/login"
        className="inline-flex items-center justify-center w-full font-medium rounded-lg px-4 py-2 bg-[var(--color-primary-600)] text-white hover:bg-[var(--color-primary-700)]"
      >
        Back to login
      </Link>
    </div>
  );
};
