// Optimizes DBT's images at build time: every image below <resourcesDir>/dbt/images is written,
// optimized, to the same path below <targetDir>/dbt/images (over the plain copy Maven made).
// The originals in git stay unchanged, and new images are optimized automatically.
// This replaces Grunt's "imagemin" task (DBT-431).
//
// - PNG: lossless (pixels stay the same), with oxipng from @napi-rs/image (prebuilt, nothing to compile)
// - SVG: svgo, as Grunt's imagemin did
// - everything else (GIF, ...): left as Maven copied it

import { mkdir, readdir, readFile, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { losslessCompressPng } from '@napi-rs/image'
import { optimize } from 'svgo'

export async function optimizeImages(resourcesDir, targetDir) {
  const sourceDir = join(resourcesDir, 'dbt', 'images')
  const outputDir = join(targetDir, 'dbt', 'images')
  const files = (await readdir(sourceDir, { recursive: true }))
    .filter((file) => /\.(png|svg)$/i.test(file))
    .sort()

  let before = 0
  let after = 0
  for (const file of files) {
    const input = await readFile(join(sourceDir, file))
    const output = /\.png$/i.test(file)
      ? await losslessCompressPng(input, { strip: true })
      : Buffer.from(optimize(input.toString('utf8'), { path: file, multipass: true }).data)

    const target = join(outputDir, file)
    await mkdir(dirname(target), { recursive: true })
    // keep the original if optimizing did not make it smaller
    await writeFile(target, output.length < input.length ? output : input)
    before += input.length
    after += Math.min(output.length, input.length)
  }
  console.log(`optimized ${files.length} images: ${Math.round(before / 1024)} KB -> ${Math.round(after / 1024)} KB`)
}
