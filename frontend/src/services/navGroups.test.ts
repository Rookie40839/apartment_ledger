import assert from 'node:assert/strict';
import { test } from 'node:test';
import { adminNav, residentNav } from './navItems.ts';
import { activeNavItem, navGroups } from './navGroups.ts';

const shape = (role: string, roles: string[] = [role]) =>
  Object.fromEntries(navGroups(adminNav(role, roles)).map((g) => [g.label, g.items.map((i) => i.label)]));
const account = (role: string, roles: string[] = [role]) =>
  adminNav(role, roles).filter((i) => i.group === 'Account').map((i) => i.label);

test('an admin gets every category', () => {
  assert.deepEqual(shape('ADMIN'), {
    Home: ['Dashboard'],
    Billing: ['Bills', 'Generate Bills', 'Record Payment', 'Payments & Adjustments'],
    Accounts: ['Society Ledger', 'Expenses', 'Reports'],
    Residents: ['Flats', 'Invites', 'Approvals'],
    Society: ['Community', 'Helpdesk', 'Documents'],
  });
});

test('pages a role may not open are left out, and so is a category with none left', () => {
  const accountant = shape('ACCOUNTANT');
  assert.equal('Residents' in accountant, false);
  assert.deepEqual(accountant.Society, ['Community', 'Helpdesk']);
  assert.deepEqual(accountant.Billing, ['Bills', 'Generate Bills', 'Record Payment', 'Payments & Adjustments']);
  assert.deepEqual(shape('AUDITOR').Billing, ['Bills', 'Payments & Adjustments']);
});

test('the account menu shows the platform page to the platform team only', () => {
  assert.deepEqual(account('SUPER_ADMIN'), ['My Profile', 'Settings', 'Audit Log']);
  assert.deepEqual(account('SUPER_ADMIN', ['SUPER_ADMIN', 'PLATFORM_ADMIN']), ['My Profile', 'Settings', 'Audit Log', 'Platform: New Societies']);
});

test('every page is under a category, the account button or the bell', () => {
  for (const nav of [adminNav('ADMIN', ['ADMIN', 'PLATFORM_ADMIN']), residentNav]) {
    assert.deepEqual(nav.filter((i) => !i.group).map((i) => i.label), ['Notifications']);
  }
  assert.equal(adminNav('ADMIN', ['ADMIN', 'PLATFORM_ADMIN']).length, 19);
});

test('residents get five single pages', () => {
  assert.deepEqual(navGroups(residentNav).map((g) => g.items.length), [1, 1, 1, 1, 1]);
});

test('a detail page belongs to its list page, and similar addresses do not mix', () => {
  const nav = adminNav('ADMIN', ['ADMIN']);
  assert.equal(activeNavItem(nav, '/admin/helpdesk/42')?.label, 'Helpdesk');
  assert.equal(activeNavItem(nav, '/admin/billing/generate')?.label, 'Generate Bills');
  assert.equal(activeNavItem(residentNav, '/resident/dues/7')?.label, 'My Dues');
  assert.equal(activeNavItem(nav, '/admin/flatsy'), undefined);
});
