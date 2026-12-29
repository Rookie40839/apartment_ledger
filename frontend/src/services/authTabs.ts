export type SignInTab = 'resident' | 'admin';
export type AuthTab = SignInTab | 'register';

export const SIGN_IN_TAB_KEY = 'al.signInTab';

export const loginPath = (tab: SignInTab) => `/login?as=${tab}`;

/** The tab to open: the link's ?as=, else the one last used to sign in here, else Resident. */
export const signInTab = (as: string | null, remembered: string | null): SignInTab => {
  for (const v of [as, remembered]) {
    if (v === 'admin' || v === 'resident') return v;
  }
  return 'resident';
};
