import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { readTokens, scales, themeCss } from '../theme.tokens.mjs';

test('src/theme.css matches docs/design/tokens.json (run npm run gen:theme after changing tokens)', () => {
  const onDisk = readFileSync(new URL('./theme.css', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
  assert.equal(onDisk, themeCss());
});

test('every token colour is a theme variable and the brand anchors are pinned', () => {
  const t = readTokens();
  const css = themeCss(t);
  for (const v of Object.values(t.color)) assert.ok(css.includes(`: ${v};`), v);
  assert.equal(t.color.forest, '#1F473A');
  const s = scales(t.color);
  assert.equal(s.primary[600], t.color.action);
  assert.equal(s.primary[700], t.color.forest);
  assert.equal(s.neutral[100], t.color.page);
  assert.equal(s.neutral[900], t.color.text);
});

test('radii and fonts come from the tokens', () => {
  const t = readTokens();
  const css = themeCss(t);
  assert.ok(css.includes(`--radius-card: ${t.radius.card}px;`));
  assert.ok(css.includes(`--radius-button: ${t.radius.button}px;`));
  assert.ok(css.includes(`font-family: '${t.font.sans.family}'`));
});
