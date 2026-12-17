import { test } from 'node:test';
import assert from 'node:assert/strict';
import { isApiPath, isShellRoute, pushContent } from './rules.ts';

test('the service worker leaves every API and actuator request alone', () => {
  for (const p of ['/api', '/api/v1/auth/refresh', '/api/v1/ads', '/actuator/health/readiness']) assert.ok(isApiPath(p), p);
  for (const p of ['/', '/dashboard', '/admin/api-keys', '/apidocs', '/assets/index.js']) assert.ok(!isApiPath(p), p);
});

test('only app routes get the cached shell', () => {
  for (const p of ['/', '/login', '/dashboard', '/admin/helpdesk/abc']) assert.ok(isShellRoute(p), p);
  for (const p of ['/api/v1/me', '/actuator/health', '/privacy-policy.html', '/delete-account.html', '/x.pdf']) assert.ok(!isShellRoute(p), p);
});

test('push content comes from the FCM notification block', () => {
  assert.deepEqual(pushContent({ notification: { title: 'Bill ready', body: 'December bill: ₹3,600' } }), {
    title: 'Bill ready', body: 'December bill: ₹3,600', link: '/',
  });
});

test('push links stay on this site', () => {
  assert.equal(pushContent({ data: { link: '/resident/dues' } }).link, '/resident/dues');
  assert.equal(pushContent({ data: { link: 'https://evil.example' } }).link, '/');
  assert.equal(pushContent({ data: { link: '//evil.example' } }).link, '/');
});

test('a push opens the website page for what it is about', () => {
  assert.equal(pushContent({ data: { link: '/resident/dues/bill/b1' } }).link, '/resident/dues/b1');
  assert.equal(pushContent({ data: { link: '/community/notices/n1' } }).link, '/resident/community');
  assert.equal(pushContent({ data: { link: '/admin/accounting/payments/submitted' } }).link, '/admin/accounting/adjustments?tab=to-confirm');
  assert.equal(pushContent({ data: { link: '/admin' } }).link, '/admin/dashboard');
});

test('odd payloads still give a notification', () => {
  assert.equal(pushContent(null).title, 'ApartmentLedger');
  assert.equal(pushContent('plain text').body, 'plain text');
});
