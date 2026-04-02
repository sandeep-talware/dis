import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import path from 'path';

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],

  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },

  server: {
    port: 3000,
    proxy: {
      // Proxy all /api/* requests to the Spring Boot backend
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        secure: false,
        // SSE requires special handling — disable buffering
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.setHeader('Accept', 'application/json, text/event-stream');
          });
        },
      },
    },
  },

  build: {
    outDir: 'build',
    sourcemap: false,
    // Raise chunk warning limit to 800kB (MUI is large)
    chunkSizeWarningLimit: 800,
    rollupOptions: {
      output: {
        manualChunks: {
          // Split vendor libs into separate chunks for better caching
          'react-vendor':  ['react', 'react-dom', 'react-router-dom'],
          'mui-vendor':    ['@mui/material', '@mui/icons-material', '@emotion/react', '@emotion/styled'],
          'query-vendor':  ['@tanstack/react-query'],
          'data-vendor':   ['@mui/x-data-grid'],
        },
      },
    },
  },

  // Expose env vars to the client via import.meta.env
  define: {
    __APP_VERSION__: JSON.stringify(process.env.npm_package_version),
  },
});
