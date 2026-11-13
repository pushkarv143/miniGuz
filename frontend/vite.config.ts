/// <reference types="vitest" />
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '');
  return {
    plugins: [react()],
    server: {
      port: 3000,
      strictPort: true,
      // Same-origin in dev: the browser sees one site, so the HttpOnly refresh
      // cookie (Path=/api/v1/auth) works without any CORS setup.
      proxy: {
        '/api': { target: env.VITE_BACKEND_URL || 'http://localhost:9090', changeOrigin: false },
      },
    },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      css: false,
    },
  };
});
