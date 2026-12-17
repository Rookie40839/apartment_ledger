import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';

const src = new URL('../', import.meta.url);

/** toISOString is UTC: until 05:30 in India it gives yesterday. Default dates come from todayInIndia. */
test('no page or component takes today from UTC', () => {
  const bad = (readdirSync(src, { recursive: true }) as string[])
    .filter((f) => f.endsWith('.tsx'))
    .filter((f) => /new Date\(\)\.toISOString\(\)/.test(readFileSync(new URL(f.replaceAll('\\', '/'), src), 'utf8')));
  assert.deepEqual(bad, []);
});
