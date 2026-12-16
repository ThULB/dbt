// Minifies DBT's own scripts: every <name>.js below resourcesDir becomes <name>.min.js (+ .map)
// at the same path below targetDir. This replaces Grunt's "uglify" task (DBT-431).
//
// The files are old-style scripts with global variables and functions that other scripts and the
// pages use. So they are only minified, not bundled (a bundle would wrap them in a function and the
// globals would be gone), and names are not shortened (mangle: false, as in Grunt).

import { mkdir, readdir, readFile, writeFile } from 'node:fs/promises'
import { basename, dirname, join } from 'node:path'
import { minify } from 'terser'

// banner: comment written at the top of every .min.js (license note, as Grunt's banner)
export async function minifyScripts(resourcesDir, targetDir, banner) {
  const files = (await readdir(resourcesDir, { recursive: true }))
    .filter((file) => file.endsWith('.js') && !file.endsWith('.min.js'))
    .sort()

  for (const file of files) {
    const source = basename(file)
    const target = source.replace(/\.js$/, '.min.js')
    const code = await readFile(join(resourcesDir, file), 'utf8')

    const result = await minify({ [source]: code }, {
      compress: true,
      mangle: false,
      format: { comments: false, preamble: banner },
      // the original <name>.js is copied next to the .min.js by Maven, so the map can point to it
      sourceMap: { filename: target, url: `${target}.map` },
    })

    const outDir = join(targetDir, dirname(file))
    await mkdir(outDir, { recursive: true })
    await writeFile(join(outDir, target), result.code)
    await writeFile(join(outDir, `${target}.map`), result.map)
    console.log(`minified ${file}`)
  }
}
