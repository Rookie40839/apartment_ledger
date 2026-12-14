// Writes src/theme.css from docs/design/tokens.json. Run: npm run gen:theme
import { writeFileSync } from 'node:fs';
import { themeCss } from '../theme.tokens.mjs';

const out = new URL('../src/theme.css', import.meta.url);
writeFileSync(out, themeCss());
console.log(`wrote ${out.pathname}`);
