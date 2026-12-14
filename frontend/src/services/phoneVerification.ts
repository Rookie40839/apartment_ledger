/**
 * WB2: proves a mobile number by SMS with Firebase phone auth and an invisible reCAPTCHA, the web
 * twin of mobile/lib/core/phone_verification.dart. Only used when GET /app/config says
 * smsVerificationRequired. The Firebase project settings are build-time identifiers, not secrets:
 * VITE_FIREBASE_API_KEY, VITE_FIREBASE_AUTH_DOMAIN, VITE_FIREBASE_PROJECT_ID, VITE_FIREBASE_APP_ID.
 * Firebase is loaded on demand so pages that never verify a phone do not download it.
 */
import type { ConfirmationResult, RecaptchaVerifier } from 'firebase/auth';

export class PhoneVerificationError extends Error {}

const env = import.meta.env;
const firebaseOptions = {
  apiKey: env.VITE_FIREBASE_API_KEY as string | undefined,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN as string | undefined,
  projectId: env.VITE_FIREBASE_PROJECT_ID as string | undefined,
  appId: env.VITE_FIREBASE_APP_ID as string | undefined,
};

export const phoneVerificationConfigured = () =>
  !!(firebaseOptions.apiKey && firebaseOptions.authDomain && firebaseOptions.projectId && firebaseOptions.appId);

const messageFor = (code: string | undefined) => {
  switch (code) {
    case 'auth/invalid-phone-number':
      return 'That mobile number is not valid.';
    case 'auth/too-many-requests':
    case 'auth/quota-exceeded':
      return 'Too many attempts. Please try again later.';
    case 'auth/invalid-verification-code':
      return 'That code is not correct.';
    case 'auth/code-expired':
    case 'auth/session-expired':
      return 'The code expired. Request a new one.';
    case 'auth/network-request-failed':
      return 'No connection. Check your internet and try again.';
    case 'auth/captcha-check-failed':
      return 'The robot check failed. Reload the page and try again.';
    default:
      return 'Could not verify the number. Please try again.';
  }
};

const codeOf = (e: unknown) => (typeof e === 'object' && e && 'code' in e ? String((e as { code: unknown }).code) : undefined);

const loadAuth = async () => {
  const [{ initializeApp, getApps }, auth] = await Promise.all([import('firebase/app'), import('firebase/auth')]);
  const app = getApps()[0] ?? initializeApp(firebaseOptions);
  return { auth, instance: auth.getAuth(app) };
};

/** One verification on one form. `buttonId` is the element the invisible reCAPTCHA attaches to. */
export class FirebasePhoneVerifier {
  private confirmation: ConfirmationResult | null = null;
  private verifier: RecaptchaVerifier | null = null;
  private readonly buttonId: string;

  constructor(buttonId: string) {
    this.buttonId = buttonId;
  }

  async sendCode(e164: string): Promise<void> {
    if (!phoneVerificationConfigured()) {
      throw new PhoneVerificationError('Phone verification is not set up on this website. Contact support.');
    }
    try {
      const { auth, instance } = await loadAuth();
      this.verifier?.clear();
      this.verifier = new auth.RecaptchaVerifier(instance, this.buttonId, { size: 'invisible' });
      this.confirmation = await auth.signInWithPhoneNumber(instance, e164, this.verifier);
    } catch (e) {
      this.verifier?.clear();
      this.verifier = null;
      throw new PhoneVerificationError(messageFor(codeOf(e)));
    }
  }

  /** Checks the code and returns the Firebase ID token the server verifies, then signs out of Firebase. */
  async confirm(code: string): Promise<string> {
    if (!this.confirmation) throw new PhoneVerificationError('Send a code first.');
    try {
      const { instance } = await loadAuth();
      const cred = await this.confirmation.confirm(code.trim());
      const token = await cred.user.getIdToken();
      await instance.signOut();
      return token;
    } catch (e) {
      throw new PhoneVerificationError(messageFor(codeOf(e)));
    }
  }

  dispose() {
    this.verifier?.clear();
    this.verifier = null;
  }
}
