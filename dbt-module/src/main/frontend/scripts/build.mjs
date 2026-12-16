// DBT frontend build (DBT-431).
//
// 1. Player bundles: each one is built as a classic script (IIFE), so pages can load it with a plain
//    <script> tag. Vite can build only one IIFE bundle per run, so Vite runs once per bundle.
// 2. DBT's own scripts (src/main/resources/META-INF/resources/**/*.js): only minified, see minify-scripts.mjs.
// 3. Third-party libraries: copied from node_modules to dbt/assets, see copy-libraries.mjs.
// 4. DBT's images (dbt/images): optimized copies in target, see optimize-images.mjs.
//
// Usage: node scripts/build.mjs [--targetDir=<META-INF/resources in target>] [--resourcesDir=<META-INF/resources in src>]
//          [--projectName=<artifactId>] [--projectVersion=<version>] [--projectUrl=<url>]
//   defaults: --targetDir=./dist  --resourcesDir=../resources/META-INF/resources  --projectName=dbt-module
//   The project values come from Maven and are used for the license comment in the minified scripts.

import { build } from 'vite'
import { copyLibraries } from './copy-libraries.mjs'
import { minifyScripts } from './minify-scripts.mjs'
import { optimizeImages } from './optimize-images.mjs'

const arg = (name, fallback) => {
  const found = process.argv.slice(2).find((a) => a.startsWith(`--${name}=`))
  return found ? found.substring(name.length + 3) : fallback
}

const targetDir = arg('targetDir', 'dist')
const resourcesDir = arg('resourcesDir', '../resources/META-INF/resources')
const assetsDir = `${targetDir}/dbt/assets`

// license comment for DBT's own minified scripts, same text as Grunt's uglify banner
const banner = [
  '/*!',
  ` * ${arg('projectName', 'dbt-module')} v${arg('projectVersion', 'dev')}`,
  ` * Homepage: ${arg('projectUrl', 'https://www.db-thueringen.de')}`,
  ` * Copyright 2013-${new Date().getFullYear()} René Adler (eagle) and others`,
  ' * Licensed under GPL-3.0',
  '*/',
].join('\n')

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
      outDir: `${assetsDir}/${bundle.dir}`,
      // license texts of all bundled packages, next to the bundle
      license: { fileName: `${bundle.name}.min.js.LICENSE.md` },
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

await minifyScripts(resourcesDir, targetDir, banner)
await copyLibraries(assetsDir)
await optimizeImages(resourcesDir, targetDir)
