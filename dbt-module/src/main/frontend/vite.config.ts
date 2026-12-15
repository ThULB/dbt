import { defineConfig } from 'vite'

// Shared Vite settings for DBT's frontend files (DBT-431).
// The bundles themselves (entry, output name) are defined in scripts/build.mjs.
export default defineConfig({
  // The bundles are loaded directly by the browser, not by another bundler.
  define: {
    'process.env.NODE_ENV': JSON.stringify('production'),
  },
  build: {
    sourcemap: true,
    // Never empty the output folder: Grunt writes to dbt/assets too.
    emptyOutDir: false,
  },
})
