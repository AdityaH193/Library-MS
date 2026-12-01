import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    /*
     * Proxy /api to Spring Boot during development.
     *
     * This keeps the browser on a single origin, so GETs need no preflight.
     *
     * It does NOT make the app immune to CORS, which an earlier version of this
     * comment claimed and which cost an afternoon. A browser attaches `Origin`
     * to every non-GET request even when it is same-origin, and the proxy
     * forwards that header to :8080 untouched. So Spring still judges every
     * POST - login and registration included - against its allow-list, and an
     * origin that is not on it is refused with 403 before authorisation runs.
     *
     * If `port` below is taken, Vite moves to 5174 and upwards, changing that
     * Origin. The backend's development default therefore allows any loopback
     * port; see app.cors.allowed-origins in application.properties.
     */
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  build: {
    // Videos live in public/ and are served as-is; only code is chunked.
    rollupOptions: {
      output: {
        manualChunks: {
          react: ['react', 'react-dom', 'react-router-dom'],
        },
      },
    },
  },
});
