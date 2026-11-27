import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    // Same-origin setup in development too: /api goes to the API on port 8700, /simulator/api to the simulator.
    proxy: {
      '/api': 'http://127.0.0.1:8700',
      '/simulator/api': { target: 'http://127.0.0.1:8702', rewrite: (path) => path.replace(/^\/simulator/, '') },
    },
  },
})
