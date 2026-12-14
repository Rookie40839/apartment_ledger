import { test } from 'node:test';
import assert from 'node:assert/strict';
import { normalizeEmail, toE164, validateEmail, validateMobile } from './validation.ts';

test('Indian numbers in any common form become +91XXXXXXXXXX', () => {
  for (const typed of ['9876543210', '09876543210', '919876543210', '+91 98765-43210', '(+91) 98765 43210']) {
    assert.equal(toE164(typed), '+919876543210', typed);
  }
});

test('mobile validation', () => {
  assert.equal(validateMobile('98765 43210'), null);
  assert.equal(validateMobile('+919876543210'), null);
  assert.equal(validateMobile('12345'), 'Enter a 10-digit mobile number.');
  assert.equal(validateMobile('5876543210'), 'Enter a 10-digit mobile number.');
  assert.equal(validateMobile(''), 'Enter a mobile number.');
});

test('email validation and normalisation', () => {
  assert.equal(validateEmail(' a@b.co '), null);
  assert.equal(validateEmail('a@b'), 'That does not look like an email address.');
  assert.equal(normalizeEmail('  Ana@Example.COM '), 'ana@example.com');
});
