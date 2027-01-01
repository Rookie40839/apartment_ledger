import { test } from 'node:test';
import assert from 'node:assert/strict';
import { webRouteFor } from './notificationLinks.ts';

test('resident links from the server open real web pages', () => {
  assert.equal(webRouteFor('/resident/bills/b1', true), '/resident/dues/b1');
  assert.equal(webRouteFor('/resident/dues/bill/b2', true), '/resident/dues/b2');
  assert.equal(webRouteFor('/resident/payments/p1/receipt', true), '/resident/dues');
  assert.equal(webRouteFor('/resident/helpdesk/c1', true), '/resident/complaints/c1');
  assert.equal(webRouteFor('/community/polls/x', true), '/resident/community');
  assert.equal(webRouteFor('/community/notices/x', true), '/resident/community');
});

test('staff links', () => {
  assert.equal(webRouteFor('/admin/helpdesk/c1', false), '/admin/helpdesk/c1');
  assert.equal(webRouteFor('/community/meetings/m', false), '/admin/community');
  assert.equal(webRouteFor('/admin/community/discussions', false), '/admin/community?tab=discussions');
  assert.equal(webRouteFor('/admin/approvals', false), '/admin/approvals');
  assert.equal(webRouteFor('/admin/accounting/payments/submitted', false), '/admin/accounting/adjustments?tab=to-confirm');
});

test('unknown or missing links go home, never to a route that does not exist', () => {
  assert.equal(webRouteFor(null, true), '/dashboard');
  assert.equal(webRouteFor('/somewhere/else', false), '/admin/dashboard');
  assert.equal(webRouteFor('/resident/bills/b1', false), '/admin/dashboard');
});
