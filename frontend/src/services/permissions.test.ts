import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  canApproveRegistrations,
  homePath,
  canEditPaymentDetails,
  canManageCommunity,
  canReopen,
  canSeeCredit,
  canWorkHelpdesk,
  canWrite,
  canWriteAccounts,
  canWriteOff,
  isPlatformAdmin,
  isStaff,
  nextStatuses,
  statusNeedsNote,
} from './permissions.ts';

test('AUDITOR sees the admin area and can change nothing', () => {
  assert.equal(isStaff('AUDITOR'), true);
  for (const f of [canWrite, canWriteAccounts, canSeeCredit, canManageCommunity, canApproveRegistrations, canEditPaymentDetails, canWorkHelpdesk]) {
    assert.equal(f('AUDITOR'), false, f.name);
  }
});

test('ACCOUNTANT keeps the books but does not run the community or approvals', () => {
  assert.equal(canWriteAccounts('ACCOUNTANT'), true);
  assert.equal(canWriteOff('ACCOUNTANT'), false);
  assert.equal(canManageCommunity('ACCOUNTANT'), false);
  assert.equal(canApproveRegistrations('ACCOUNTANT'), false);
  assert.equal(canEditPaymentDetails('ACCOUNTANT'), false);
  assert.equal(canWorkHelpdesk('ACCOUNTANT'), false);
});

test('ADMIN and SUPER_ADMIN may do everything in the society', () => {
  for (const r of ['ADMIN', 'SUPER_ADMIN', 'ROLE_ADMIN']) {
    assert.equal(canWriteAccounts(r), true, r);
    assert.equal(canWriteOff(r), true, r);
    assert.equal(canManageCommunity(r), true, r);
    assert.equal(canApproveRegistrations(r), true, r);
  }
});

test('residents are not staff; unknown roles get nothing', () => {
  assert.equal(isStaff('RESIDENT'), false);
  assert.equal(canWriteAccounts('RESIDENT'), false);
  assert.equal(canWrite(null), false);
});

test('platform admin comes from the token roles', () => {
  assert.equal(isPlatformAdmin(['SUPER_ADMIN', 'PLATFORM_ADMIN']), true);
  assert.equal(isPlatformAdmin(['SUPER_ADMIN']), false);
});

test('FX7 status moves', () => {
  assert.deepEqual(nextStatuses('OPEN').map(([s]) => s), ['IN_PROGRESS', 'CLOSED']);
  assert.deepEqual(nextStatuses('IN_PROGRESS').map(([s]) => s), ['RESOLVED', 'OPEN']);
  assert.deepEqual(nextStatuses('RESOLVED').map(([s]) => s), ['CLOSED', 'OPEN']);
  assert.deepEqual(nextStatuses('CLOSED'), []);
  assert.equal(statusNeedsNote('OPEN', 'CLOSED'), true);
  assert.equal(statusNeedsNote('IN_PROGRESS', 'RESOLVED'), true);
  assert.equal(statusNeedsNote('RESOLVED', 'CLOSED'), false);
});

test('reopen only within 7 days of resolution', () => {
  const now = new Date('2026-12-14T12:00:00Z');
  assert.equal(canReopen('RESOLVED', '2026-12-08T12:00:00Z', now), true);
  assert.equal(canReopen('CLOSED', '2026-12-07T12:00:00Z', now), true);
  assert.equal(canReopen('CLOSED', '2026-12-07T11:59:00Z', now), false);
  assert.equal(canReopen('OPEN', '2026-12-13T12:00:00Z', now), false);
  assert.equal(canReopen('RESOLVED', null, now), false);
});

test('homePath sends residents to their dashboard and every staff role to the admin one', () => {
  assert.equal(homePath('RESIDENT'), '/dashboard');
  assert.equal(homePath('ROLE_RESIDENT'), '/dashboard');
  for (const r of ['ADMIN', 'ACCOUNTANT', 'AUDITOR', 'SUPER_ADMIN']) assert.equal(homePath(r), '/admin/dashboard');
});
