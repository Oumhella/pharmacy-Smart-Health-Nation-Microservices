import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    // 5176 is the MDP redirect URI registered with G1: fail if it is taken rather than move to another port.
    port: 5176,
    strictPort: true,
    proxy: {
      '/fhir': 'http://localhost:8012',
      '/dev': 'http://localhost:8012',
    },
  },
  preview: {
    port: 5176,
    strictPort: true,
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/testSetup.ts'],
    globals: true,
  },
});
