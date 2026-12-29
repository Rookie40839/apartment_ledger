import assert from 'node:assert/strict';
import { test } from 'node:test';
import { loginPath, signInTab } from './authTabs.ts';

test('the link decides the sign-in tab, then the last one used, then Resident', () => {
  assert.equal(signInTab('admin', 'resident'), 'admin');
  assert.equal(signInTab('resident', 'admin'), 'resident');
  assert.equal(signInTab(null, 'admin'), 'admin');
  assert.equal(signInTab(null, null), 'resident');
  assert.equal(signInTab('super', 'nonsense'), 'resident');
});

test('tab links carry the tab', () => {
  assert.equal(loginPath('admin'), '/login?as=admin');
});
