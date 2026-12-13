// WB1: regenerates src/api/types.ts from a running dev backend's OpenAPI document.
// Usage: start the backend with SPRING_PROFILES_ACTIVE=dev, then `npm run gen:api`.
// API_DOCS_URL overrides the default address. The generator is pinned and run through npx
// because openapi-typescript 7 declares a TypeScript 5 peer and this project is on TypeScript 6.
import { spawnSync } from 'node:child_process';

const url = process.env.API_DOCS_URL || 'http://localhost:8080/v3/api-docs';
const result = spawnSync('npx', ['--yes', 'openapi-typescript@7.13.0', url, '-o', 'src/api/types.ts'], {
  stdio: 'inherit',
  shell: process.platform === 'win32',
});
process.exit(result.status ?? 1);
