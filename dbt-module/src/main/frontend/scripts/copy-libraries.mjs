// Copies third-party libraries from node_modules to dbt/assets, with the same rules (and so the same
// paths) as Grunt's "copy" task had. This replaces it (DBT-431).

import { existsSync } from 'node:fs'
import { copyFile, mkdir } from 'node:fs/promises'
import { basename, dirname, join } from 'node:path'
import { glob } from 'tinyglobby'

// from: folder below node_modules
// to: folder below dbt/assets
// files: glob patterns relative to "from"
// ignore: glob patterns to leave out
// flatten: copy only the file names, without sub folders
const libraries = [
  {
    from: '.', to: 'angular/js', flatten: true,
    files: ['angular/*.min.*', 'angular-translate/dist/*.min.*', 'angular-translate-loader-partial/*.min.*',
      'angular-modal-service/dst/*.min.*'],
  },
  {
    from: 'bootstrap-fileinput', to: 'bootstrap-fileinput',
    files: ['css/**', 'img/**', 'js/*min.js', 'themes/fa6/*min.js'],
  },
  { from: 'summernote/dist', to: 'summernote', files: ['font/**', 'lang/**'] },
  { from: 'summernote', to: 'summernote', flatten: true, files: ['dist/*.min.*', 'dist/*.css'] },
  { from: 'jquery-sortable', to: 'jquery/plugins', flatten: true, files: ['source/js/*min.js'] },
  { from: 'video.js/dist', to: 'video.js', files: ['**'], ignore: ['**/*.zip', 'alt/**', 'examples/**'] },
  { from: 'videojs-share/dist', to: 'videojs-share', files: ['**'] },
  { from: 'node-waves', to: 'waves', flatten: true, files: ['dist/*.min.*', 'dist/*.css'] },
]

// node_modules of the npm workspace: npm installs the packages in the workspace root (dbt-module),
// not in this project's folder, so search upwards from here
function findNodeModules() {
  for (let dir = process.cwd(); ; dir = dirname(dir)) {
    if (existsSync(join(dir, 'node_modules', '.package-lock.json'))) {
      return join(dir, 'node_modules')
    }
    if (dirname(dir) === dir) {
      throw new Error('node_modules not found, run "npm ci" in dbt-module first')
    }
  }
}

export async function copyLibraries(assetsDir) {
  const nodeModules = findNodeModules()
  let count = 0
  for (const library of libraries) {
    const cwd = join(nodeModules, library.from)
    const files = await glob(library.files, { cwd, ignore: library.ignore ?? [], onlyFiles: true })
    if (files.length === 0) {
      throw new Error(`no files found for ${library.to} in ${cwd}`)
    }
    for (const file of files) {
      const target = join(assetsDir, library.to, library.flatten ? basename(file) : file)
      await mkdir(dirname(target), { recursive: true })
      await copyFile(join(cwd, file), target)
      count++
    }
  }
  console.log(`copied ${count} library files to ${assetsDir}`)
}
