import assert from 'node:assert/strict';
import { test } from 'node:test';
import { demoPayload, emptyDemoForm, validateDemo } from './demoRequest.ts';
import { FLATS, litFlats } from './litFlats.ts';

const good = { name: ' Asha ', mobile: '98765 43210', societyName: 'Lake View', city: 'Hyderabad', flats: '120' };

test('a complete form has no errors and is sent cleaned up', () => {
  assert.deepEqual(validateDemo(good), {});
  assert.deepEqual(demoPayload(good), { name: 'Asha', mobile: '9876543210', societyName: 'Lake View', city: 'Hyderabad', flatCount: 120 });
});

test('every empty field is named', () => {
  assert.deepEqual(Object.keys(validateDemo(emptyDemoForm)).sort(), ['city', 'flats', 'mobile', 'name', 'societyName']);
});

test('flats must be a whole number in range', () => {
  for (const flats of ['0', '-4', '1.5', 'many', '20001']) assert.ok(validateDemo({ ...good, flats }).flats, flats);
});

test('the building lights exactly as many windows as flats paid, each with its own name', () => {
  for (const n of [0, 1, 41, FLATS]) assert.equal(litFlats(n).filter((f) => f.lit).length, n);
  assert.equal(new Set(litFlats(0).map((f) => f.name)).size, FLATS);
});
