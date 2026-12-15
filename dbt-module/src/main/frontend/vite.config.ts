import { defineConfig } from 'vite'

// Shared Vite build for DBT's frontend files (DBT-431).
// Maven passes --outDir (see frontend-build in dbt-module/pom.xml);
// without it, a local "npm run build" writes to ./dist.
export default defineConfig({
  build: {
    lib: {
      // Placeholder entry until the player bundles move here.
      entry: 'src/check.ts',
      name: 'DBTFrontendCheck',
      // Plain <script> tags load DBT's files, so build classic scripts, not ES modules.
      formats: ['iife'],
      fileName: () => 'check.js',
    },
  },
})
