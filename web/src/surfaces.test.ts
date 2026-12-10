import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { DIALOGS, ROUTES } from '../e2e/surfaces'

/** Every source file of the panel. */
function sources(directory: string): string[] {
  return readdirSync(directory).flatMap((name) => {
    const path = join(directory, name)
    return statSync(path).isDirectory() ? sources(path) : path.endsWith('.tsx') || path.endsWith('.ts') ? [path] : []
  })
}

const SOURCE = join(import.meta.dirname)

describe('the mechanical check walks every surface of the panel', () => {
  it('walks every route of the router, and no route the router does not have', () => {
    const router = readFileSync(join(SOURCE, 'app/router.tsx'), 'utf8')
    const paths = [...router.matchAll(/path: '([^']+)'/g)].map((match) => match[1])
    if (/index: true/.test(router)) {
      paths.push('/')
    }
    expect([...paths].sort()).toEqual([...ROUTES].sort())
  })

  it('opens every confirmation of the shared dialog, by the key of its question', () => {
    const keys = new Set<string>()
    for (const file of sources(SOURCE).filter((path) => !path.endsWith('.test.ts'))) {
      const text = readFileSync(file, 'utf8')
      for (const match of text.matchAll(/confirm\(\s*t\('([^']+)'/g)) {
        keys.add(match[1] ?? '')
      }
      for (const match of text.matchAll(/confirm\(\s*\{\s*title: t\('([^']+)'/g)) {
        keys.add(match[1] ?? '')
      }
    }
    expect([...keys].sort()).toEqual([...DIALOGS].sort())
  })

  // The check opens each screen once and measures it at every width by resizing the window: that is the same as opening
  // it at each width only while the width changes nothing but the CSS. A screen that read the window's size in its code
  // could lay out one way when opened at a width and another when resized to it.
  it('reads no width of the window in its code, so that a screen resized lays out as one opened at that width', () => {
    const readers =
      /\b(matchMedia|innerWidth|outerWidth|clientWidth|offsetWidth|scrollWidth|getBoundingClientRect|getClientRects|ResizeObserver|visualViewport|onresize)\b|\bscreen\.(width|availWidth)\b|addEventListener\(\s*['"]resize['"]/
    const found = sources(SOURCE)
      .filter((path) => !path.endsWith('.test.ts'))
      .flatMap((file) =>
        readFileSync(file, 'utf8')
          .split('\n')
          .flatMap((line, index) => (readers.test(line) ? [`${file}:${String(index + 1)}: ${line.trim()}`] : [])),
      )
    expect(found).toEqual([])
  })
})
