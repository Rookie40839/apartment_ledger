import { test } from 'node:test';
import assert from 'node:assert/strict';
import { adScreenFor, safeAdLink } from './ads.ts';

test('home, dues, helpdesk, documents, ledger and flats pages carry ads', () => {
  assert.equal(adScreenFor('/dashboard'), 'HOME');
  assert.equal(adScreenFor('/admin/dashboard/'), 'HOME');
  assert.equal(adScreenFor('/resident/dues'), 'DUES');
  assert.equal(adScreenFor('/admin/helpdesk'), 'HELPDESK');
  assert.equal(adScreenFor('/admin/flats'), 'RESIDENTS');
});

test('payment, receipt, sign-in, registration and account pages never do', () => {
  for (const p of ['/resident/dues/abc', '/admin/accounting/payments/record', '/login', '/register/resident',
    '/forgot-password', '/resident/profile', '/admin/profile', '/account-status', '/resident/complaints/x']) {
    assert.equal(adScreenFor(p), null, p);
  }
});

test('only https ad links open', () => {
  assert.equal(safeAdLink('https://example.com/offer'), 'https://example.com/offer');
  assert.equal(safeAdLink('http://example.com'), null);
  assert.equal(safeAdLink('javascript:alert(1)'), null);
  assert.equal(safeAdLink('not a url'), null);
  assert.equal(safeAdLink(null), null);
});
