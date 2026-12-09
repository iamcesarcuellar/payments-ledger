import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  build: {
    // Every page is a script of its own, and so are each language's texts, fetched when the language is chosen. What is left
    // in the main script is the panel's frame: React, the router, TanStack Query, i18next and the icons, measured at 586 kB
    // minified (185 kB compressed). The warning is set just above it, so a page or a language that lands in it shows.
    chunkSizeWarningLimit: 600,
  },
  server: {
    // Same-origin setup in development too: /api goes to the API on port 8700, /simulator/api to the simulator.
    proxy: {
      '/api': 'http://127.0.0.1:8700',
      '/simulator/api': { target: 'http://127.0.0.1:8702', rewrite: (path) => path.replace(/^\/simulator/, '') },
    },
  },
})
