import { cleanMobile, validateMobile } from './validation.ts';

/** The "Book a demo" form: what the visitor typed, and what POST /demo-requests takes. */

export interface DemoForm {
  name: string;
  mobile: string;
  societyName: string;
  city: string;
  flats: string;
}

export type DemoErrors = Partial<Record<keyof DemoForm, string>>;

export const emptyDemoForm: DemoForm = { name: '', mobile: '', societyName: '', city: '', flats: '' };

/** Same rules as the server's DemoRequestForm. An empty object means the form can be sent. */
export const validateDemo = (f: DemoForm): DemoErrors => {
  const errors: DemoErrors = {};
  if (!f.name.trim()) errors.name = 'Enter your name.';
  const mobile = validateMobile(f.mobile);
  if (mobile) errors.mobile = mobile;
  if (!f.societyName.trim()) errors.societyName = "Enter your society's name.";
  if (!f.city.trim()) errors.city = 'Enter your city.';
  const flats = Number(f.flats);
  if (!/^\d+$/.test(f.flats.trim()) || flats < 1 || flats > 20000) errors.flats = 'Enter the number of flats.';
  return errors;
};

export const demoPayload = (f: DemoForm) => ({
  name: f.name.trim(),
  mobile: cleanMobile(f.mobile),
  societyName: f.societyName.trim(),
  city: f.city.trim(),
  flatCount: Number(f.flats),
});
