import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { buildCsp, caddySnippet, cspDirectives } from '../csp.policy.mjs';

test('deploy/csp.caddy matches csp.policy.mjs (run npm run gen:csp after changing the policy)', () => {
  const onDisk = readFileSync(new URL('../../deploy/csp.caddy', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
  assert.equal(onDisk, caddySnippet());
});

test('only the hosts WB2 needs are allowed to run scripts', () => {
  assert.deepEqual(cspDirectives()['script-src'], [
    "'self'",
    'https://checkout.razorpay.com',
    'https://www.google.com/recaptcha/',
    'https://www.gstatic.com/recaptcha/',
  ]);
  const policy = buildCsp();
  assert.ok(!policy.includes("'unsafe-eval'"));
  assert.ok(!/script-src[^;]*'unsafe-inline'/.test(policy));
  assert.ok(policy.includes("object-src 'none'"));
});

test('the meta form drops frame-ancestors, which browsers ignore in meta', () => {
  assert.ok(buildCsp().includes("frame-ancestors 'none'"));
  assert.ok(!buildCsp({ forMeta: true }).includes('frame-ancestors'));
});

test('the Firebase auth domain is added to frame-src when known', () => {
  assert.ok(buildCsp({ firebaseAuthDomain: 'demo.firebaseapp.com' }).includes('https://demo.firebaseapp.com'));
  assert.ok(caddySnippet().includes('https://{$FIREBASE_AUTH_DOMAIN}'));
});
