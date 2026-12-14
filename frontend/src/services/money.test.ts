import { test } from 'node:test';
import assert from 'node:assert/strict';
import { toPaise } from './money.ts';

test('rupees typed by a person become paise without floating point', () => {
  assert.equal(toPaise('1250'), 125000);
  assert.equal(toPaise('1,250.5'), 125050);
  assert.equal(toPaise('₹ 0.07'), 7);
  assert.equal(toPaise('19.99'), 1999); // 19.99 * 100 is 1998.9999999999998 in floats
  assert.equal(toPaise('1.234'), null);
  assert.equal(toPaise('-5'), null);
  assert.equal(toPaise('abc'), null);
  assert.equal(toPaise(''), null);
});
