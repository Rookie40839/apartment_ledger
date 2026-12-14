import { defineConfig, loadEnv, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { VitePWA } from 'vite-plugin-pwa'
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
      // WB4: installable app. The worker (src/sw/sw.ts) precaches only the built shell and static
      // files and never caches /api; "prompt" shows the new-version bar instead of reloading by itself.
      VitePWA({
        strategies: 'injectManifest',
        srcDir: 'src/sw',
        filename: 'sw.ts',
        registerType: 'prompt',
        injectRegister: false,
        injectManifest: {
          // App shell and small static files. Fonts (2 MB of TTF) are left to the HTTP cache, and
          // the public policy pages are always fetched fresh.
          globPatterns: ['**/*.{js,css,html,svg,png,ico,webmanifest}'],
          globIgnores: ['privacy-policy.html', 'delete-account.html', 'fonts/**'],
        },
        includeAssets: ['favicon.svg', 'icons/apple-touch-icon-180.png'],
        manifest: {
          id: '/',
          name: 'ApartmentLedger',
          short_name: 'Ledger',
          description: 'Society accounts, dues and community, in one ledger.',
          lang: 'en-IN',
          start_url: '/',
          scope: '/',
          display: 'standalone',
          orientation: 'any',
          theme_color: '#1F473A',
          background_color: '#EDF2EE',
          categories: ['finance', 'productivity'],
          icons: [
            { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png', purpose: 'any' },
            { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
            { src: '/icons/maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
          ],
        },
        devOptions: { enabled: false },
      }),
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
