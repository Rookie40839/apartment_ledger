import { defineConfig, loadEnv, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { buildCsp } from './csp.policy.mjs'

/**
 * WB2: the Content Security Policy as a <meta> tag in the built index.html. Build only: the dev
 * server injects an inline script for React hot reload that a strict policy would block.
 * Caddy sends the same policy as a header (deploy/csp.caddy).
 */
const cspMeta = (firebaseAuthDomain: string | undefined): Plugin => ({
  name: 'apartmentledger-csp-meta',
  apply: 'build',
  transformIndexHtml: () => [
    {
      tag: 'meta',
      attrs: { 'http-equiv': 'Content-Security-Policy', content: buildCsp({ firebaseAuthDomain, forMeta: true }) },
      injectTo: 'head-prepend',
    },
  ],
})

// https://vitejs.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  return {
    plugins: [
      tailwindcss(),
      react(),
      cspMeta(env.VITE_FIREBASE_AUTH_DOMAIN || undefined),
    ],
    server: {
      port: 5173,
      proxy: {
        '/api': {
          target: 'http://localhost:8080',
          changeOrigin: true,
          secure: false,
        }
      }
    }
  }
})
