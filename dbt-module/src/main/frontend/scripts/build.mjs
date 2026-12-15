// Builds each DBT bundle as a classic script (IIFE), so pages can load it with a plain <script> tag.
// Vite can build only one IIFE bundle per run, so this script runs Vite once per bundle.
//
// Usage: node scripts/build.mjs [--outDir=<dbt/assets folder>]   (default: ./dist)

import { build } from 'vite'

const outDirArg = process.argv.slice(2).find((arg) => arg.startsWith('--outDir='))
const outDir = outDirArg ? outDirArg.substring('--outDir='.length) : 'dist'

// name: output file name without ".min.js" / ".min.css"
// dir: folder below dbt/assets
// global: name of the global variable for the bundle's exports
const bundles = [
  { name: 'embed', entry: 'src/player/ts/embed.ts', dir: 'media', global: 'DBTMediaEmbed' },
  { name: 'player', entry: 'src/player/ts/player.ts', dir: 'media', global: 'DBTMediaPlayer' },
  { name: 'player-small', entry: 'src/player/ts/player-small.ts', dir: 'media', global: 'DBTMediaPlayerSmall' },
]

for (const bundle of bundles) {
  await build({
    build: {
      outDir: `${outDir}/${bundle.dir}`,
      lib: {
        entry: bundle.entry,
        name: bundle.global,
        formats: ['iife'],
        fileName: () => `${bundle.name}.min.js`,
        cssFileName: `${bundle.name}.min`,
      },
    },
  })
}
