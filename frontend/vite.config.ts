import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'path'

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      '@': path.resolve(import.meta.dirname, './src'),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/actuator': { target: process.env.VITE_API_BASE_URL || 'http://localhost:8080', changeOrigin: true, secure: false },
      '/api': {
        target: process.env.VITE_API_BASE_URL || 'http://localhost:8080',
        changeOrigin: true,
        secure: false,
        configure: (proxy) => {
          proxy.on('error', (_err, _req, res) => {
            if (res && 'writeHead' in res && !res.headersSent) {
              res.writeHead(503, { 'Content-Type': 'application/json' })
              res.end(
                JSON.stringify({
                  success: false,
                  message:
                    'Spring Boot backend (http://localhost:8080) is currently offline. Start the backend or use Demo Data mode.',
                  errors: ['ECONNREFUSED: Backend service not reachable on port 8080'],
                })
              )
            }
          })
        },
      },
    },
  },
})
