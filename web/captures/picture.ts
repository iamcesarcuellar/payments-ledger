import { mkdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { expect, type Locator, type Page } from '@playwright/test'
import { FOLDER, LANGUAGE, THEMES } from './run'
import { steady } from './stage'

/** Notes what the manifest says of a scene's files, but for the commit: deploy/captures/keep.mjs reads it. */
export function note(page: Page, scene: string, files: { file: string; themes: string[] }[]): void {
  const { width, height } = page.viewportSize() ?? { width: 0, height: 0 }
  const window = `${String(width)}x${String(height)}`
  const notes = files.map(({ file, themes }) => ({ file, scene, language: LANGUAGE, themes, window }))
  mkdirSync(FOLDER, { recursive: true })
  writeFileSync(join(FOLDER, `${scene}.json`), `${JSON.stringify(notes, null, 2)}\n`)
}

/** How much of what is around it a picture shows, in pixels. Two cards are farther apart than this: no other shows up cut. */
const MARGIN = 16

interface Box {
  x: number
  y: number
  width: number
  height: number
}

/** The box that holds all of these elements, whole: it fails when one is out of the window, or when a table hides a column. */
async function boxAround(page: Page, elements: Locator[]): Promise<Box> {
  const boxes = await Promise.all(
    elements.map((element) =>
      element.evaluate((node) => {
        const { left, top, right, bottom } = node.getBoundingClientRect()
        const tables = [node, ...node.querySelectorAll('[role="region"]')]
        return { left, top, right, bottom, whole: tables.every((table) => table.scrollWidth <= table.clientWidth) }
      }),
    ),
  )
  const x = Math.min(...boxes.map((box) => box.left)) - MARGIN
  const y = Math.min(...boxes.map((box) => box.top)) - MARGIN
  const width = Math.max(...boxes.map((box) => box.right)) + MARGIN - x
  const height = Math.max(...boxes.map((box) => box.bottom)) + MARGIN - y
  const window = page.viewportSize() ?? { width: 0, height: 0 }
  const whole = boxes.every((box) => box.whole)
  const inside = x >= 0 && y >= 0 && x + width <= window.width && y + height <= window.height
  expect(whole, 'no table that the picture shows hides a column').toBe(true)
  expect(inside, `what the picture shows fits in the window: ${JSON.stringify({ x, y, width, height })}`).toBe(true)
  return { x, y, width, height }
}

/**
 * Takes a scene's picture in every theme: the elements that it shows, whole; or, with none, the whole window. Where the panel
 * looks the same in both themes the two files would be the same, and there is only one, of both.
 */
export async function take(page: Page, scene: string, ...elements: Locator[]): Promise<void> {
  await elements[0]?.evaluate((node, above) => {
    window.scrollBy(0, node.getBoundingClientRect().top - above)
  }, 2 * MARGIN)
  await page.mouse.move(0, 0)
  await page.evaluate(() => {
    if (document.activeElement instanceof HTMLElement) {
      document.activeElement.blur()
    }
  })
  await steady(page)
  const clip = elements.length === 0 ? undefined : await boxAround(page, elements)
  const taken: { picture: Buffer; themes: string[] }[] = []
  for (const theme of THEMES) {
    await page.emulateMedia({ colorScheme: theme })
    const picture = await page.screenshot({ clip })
    const same = taken.find((other) => other.picture.equals(picture))
    if (same === undefined) {
      taken.push({ picture, themes: [theme] })
    } else {
      same.themes.push(theme)
    }
  }
  const named = taken.map((one) => ({ ...one, name: taken.length === 1 ? scene : `${scene}-${one.themes.join('-')}` }))
  mkdirSync(FOLDER, { recursive: true })
  for (const { name, picture } of named) {
    writeFileSync(join(FOLDER, `${name}.png`), picture)
  }
  note(
    page,
    scene,
    named.map(({ name, themes }) => ({ file: `${name}.webp`, themes })),
  )
}
