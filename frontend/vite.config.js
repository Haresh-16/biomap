import { defineConfig } from 'vite';

export default defineConfig({
  server: { port: 5173 },
  build: {
    target: 'es2022',
    chunkSizeWarningLimit: 1500,
    rollupOptions: {
      output: {
        // Keep the map and 3D engines in their own cacheable chunks.
        manualChunks(id) {
          if (id.includes('node_modules/three')) return 'three';
          if (id.includes('node_modules/ol') || id.includes('node_modules/geotiff')) return 'ol';
        },
      },
    },
  },
});
