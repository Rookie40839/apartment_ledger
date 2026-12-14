/** Same rules as mobile/lib/features/auth/register/registration_validation.dart. */

const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** How the server compares emails: trimmed and lower-cased. */
export const normalizeEmail = (email: string) => email.trim().toLowerCase();

export const validateEmail = (value: string): string | null => {
  const v = value.trim();
  if (!v) return 'Enter an email address.';
  if (!emailPattern.test(v)) return 'That does not look like an email address.';
  return null;
};

export const cleanMobile = (value: string) => value.replace(/[\s\-()]/g, '');

const indianNumber = /^(?:\+?91|0)?([6-9]\d{9})$/;
const mobilePattern = /^(\+91|0)?[6-9]\d{9}$/;

/** E.164 form, as Firebase reports a verified phone: +91XXXXXXXXXX for Indian numbers. */
export const toE164 = (value: string) => {
  const cleaned = cleanMobile(value);
  const m = indianNumber.exec(cleaned);
  return m ? `+91${m[1]}` : cleaned;
};

export const validateMobile = (value: string): string | null => {
  const v = cleanMobile(value);
  if (!v) return 'Enter a mobile number.';
  if (!mobilePattern.test(v)) return 'Enter a 10-digit mobile number.';
  return null;
};
