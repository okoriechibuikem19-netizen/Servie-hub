import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // Development only: the browser calls /api/... on the Vite port, and Vite
    // forwards it to Spring Boot. Same origin means no CORS, and the session
    // and CSRF cookies just work. Production needs an HTTPS reverse proxy that
    // routes /api to Spring Boot in the same way.
    // If 8080 is taken by another app, run Spring Boot on another port
    // (PORT=8081) and start Vite with API_TARGET=http://127.0.0.1:8081.
    proxy: {
      '/api': { target: process.env.API_TARGET || 'http://127.0.0.1:8080', changeOrigin: true },
    },
  },
})
