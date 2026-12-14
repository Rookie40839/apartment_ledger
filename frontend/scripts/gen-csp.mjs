// Writes deploy/csp.caddy from csp.policy.mjs. Run: npm run gen:csp
import { writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { caddySnippet } from '../csp.policy.mjs';

const out = resolve(dirname(fileURLToPath(import.meta.url)), '../../deploy/csp.caddy');
mkdirSync(dirname(out), { recursive: true });
writeFileSync(out, caddySnippet());
console.log(`wrote ${out}`);
