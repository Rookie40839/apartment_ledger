import { test } from 'node:test';
import assert from 'node:assert/strict';
import { isIosSafari, pushState, showAddToHomeScreenHint } from './pwa.ts';

const IPHONE_SAFARI = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1';
const IPHONE_CHROME = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/126.0 Mobile/15E148 Safari/604.1';
const IPAD_DESKTOP_UA = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15';
const WINDOWS_CHROME = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36';

const b = (userAgent: string, standalone = false, maxTouchPoints = 5) => ({ userAgent, standalone, maxTouchPoints });

test('the Add to Home Screen hint shows only in iPhone or iPad Safari, outside the Home Screen app', () => {
  assert.ok(showAddToHomeScreenHint(b(IPHONE_SAFARI)));
  assert.ok(showAddToHomeScreenHint(b(IPAD_DESKTOP_UA)));
  assert.ok(!showAddToHomeScreenHint(b(IPHONE_SAFARI, true)));
  assert.ok(!showAddToHomeScreenHint(b(IPHONE_CHROME)));
  assert.ok(!showAddToHomeScreenHint(b(WINDOWS_CHROME, false, 0)));
  assert.ok(!isIosSafari(b(IPAD_DESKTOP_UA, false, 0)), 'a real Mac has no touch points');
});

test('push on iPhone needs the Home Screen app first', () => {
  const f = { hasPushApi: true, configured: true, permission: 'default', registered: false };
  assert.equal(pushState(b(IPHONE_SAFARI), f), 'needs-home-screen');
  assert.equal(pushState(b(IPHONE_SAFARI, true), f), 'ask');
});

test('push states on a desktop browser', () => {
  const pc = b(WINDOWS_CHROME, false, 0);
  assert.equal(pushState(pc, { hasPushApi: false, configured: true, permission: 'default', registered: false }), 'unsupported');
  assert.equal(pushState(pc, { hasPushApi: true, configured: false, permission: 'default', registered: false }), 'not-configured');
  assert.equal(pushState(pc, { hasPushApi: true, configured: true, permission: 'denied', registered: false }), 'blocked');
  assert.equal(pushState(pc, { hasPushApi: true, configured: true, permission: 'granted', registered: true }), 'on');
  assert.equal(pushState(pc, { hasPushApi: true, configured: true, permission: 'granted', registered: false }), 'ask');
});
