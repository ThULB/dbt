import { defineConfig, type Plugin } from 'vite'
import { optimize } from 'svgo'

// In library mode Vite always inlines images into the CSS (data: URL) and does not optimize them.
// This plugin optimizes the inlined SVGs (the DBT logo) with svgo, as webpack's svgo-loader did.
const SVG_DATA_URL = /url\("data:image\/svg\+xml,([^"]*)"\)/g

function optimizeInlinedSvg(): Plugin {
  return {
    name: 'dbt-optimize-inlined-svg',
    enforce: 'post',
    generateBundle(_, bundle) {
      for (const file of Object.values(bundle)) {
        if (file.type === 'asset' && file.fileName.endsWith('.css')) {
          file.source = String(file.source).replace(SVG_DATA_URL, (_, data) => {
            const svg = optimize(decodeURIComponent(data), { multipass: true }).data
            return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`
          })
        }
      }
    },
  }
}

// Shared Vite settings for DBT's frontend files (DBT-431).
// The bundles themselves (entry, output name) are defined in scripts/build.mjs.
export default defineConfig({
  plugins: [optimizeInlinedSvg()],
  // The bundles are loaded directly by the browser, not by another bundler.
  define: {
    'process.env.NODE_ENV': JSON.stringify('production'),
  },
  build: {
    sourcemap: true,
    // The bundles are built one after another into the same folder, so it must not be emptied.
    emptyOutDir: false,
  },
})
