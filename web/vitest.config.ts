import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'

// The panel's unit tests (make test-web): what does arithmetic or decides, in Node, with no browser. Coverage is measured
// over the panel's sources and written where make coverage reads it (ADR 149). The cache stays out of the
// repository: the tools' container points it at a directory of its own.
export default defineConfig({
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  cacheDir: process.env.LEDGER_VITE_CACHE ?? 'node_modules/.vite',
  test: {
    include: ['src/**/*.test.ts'],
    setupFiles: ['vitest.setup.ts'],
    environment: 'node',
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/**/*.test.ts'],
      reporter: ['text-summary', 'json-summary'],
      reportsDirectory: 'coverage',
    },
  },
})
