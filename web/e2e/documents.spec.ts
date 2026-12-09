import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * What the repository's documents show, drawn in a browser (ADR 274). Every diagram can be drawn, and fits in a column of
 * text. Every drawing and every chart can be shown as a picture; and in them, in the light theme and in the dark one, no text
 * comes out of its canvas, lies on another or comes out of the box it was put in. The boxes of the texts are measured; no
 * picture is looked at. It needs no stack: make test-documents runs it alone.
 */
const REPOSITORY = join(import.meta.dirname, '../..')
const MERMAID = createRequire(import.meta.url).resolve('@mermaid-js/tiny')
const THEMES = ['light', 'dark'] as const

/** The widest a diagram may be, in pixels: GitHub shrinks a wider one to its column, and its words with it. */
const WIDEST = 1000

/** What a box's edge may miss by, in pixels, for how the browser rounds. */
const SLACK = 1

/**
 * How the texts are drawn to be measured: in a font that this image has, as wide as Arial, and a little apart, because a
 * reader's machine may draw them in a wider one. Were the font not there, the one after it is so wide that the check fails.
 */
const DRAWN = 'font-family: "Liberation Sans", monospace !important; letter-spacing: 0.04em'

/** The documents, or the pictures, of the repository in every language: the front pages, and everything under docs. */
function documentsThatEndIn(ending: string): string[] {
  const inside = readdirSync(join(REPOSITORY, 'docs'), { recursive: true, encoding: 'utf8' })
  const frontPages = ['README.md', 'README.es.md'].filter((file) => existsSync(join(REPOSITORY, file)))
  return [...(ending === '.md' ? frontPages : []), ...inside.map((file) => join('docs', file))]
    .filter((file) => file.endsWith(ending))
    .sort()
}

/** How a diagram begins and ends, in each of the ways that GitHub draws. */
const BEGINS = /^(?:`{3,}|~{3,}) *mermaid\b/
const ENDS = /^(?:`{3,}|~{3,})$/

/** The diagrams of a document: the line each begins at, and its text. */
function diagramsOf(file: string): { where: string; text: string }[] {
  const lines = readFileSync(join(REPOSITORY, file), 'utf8').split('\n')
  return lines.flatMap((line, index) => {
    if (!BEGINS.test(line.trim())) return []
    const end = lines.findIndex((other, at) => at > index && ENDS.test(other.trim()))
    return [{ where: `${file}:${String(index + 1)}`, text: lines.slice(index + 1, end).join('\n') }]
  })
}

interface Mermaid {
  initialize: (settings: { startOnLoad: boolean; theme: string }) => void
  render: (id: string, text: string) => Promise<{ svg: string }>
}

/** How wide the diagram is, drawn with the library GitHub draws it with; or why it cannot be drawn. */
async function draw(page: Page, text: string, theme: string): Promise<number | string> {
  return page.evaluate(
    async (diagram) => {
      const { mermaid } = window as unknown as { mermaid: Mermaid }
      mermaid.initialize({ startOnLoad: false, theme: diagram.theme })
      try {
        const { svg } = await mermaid.render('drawn', diagram.text)
        const width = Number(/viewBox="[-\d.]+ [-\d.]+ ([\d.]+) /.exec(svg)?.[1] ?? 0)
        return width > 0 ? width : 'it is drawn with no width'
      } catch (failure) {
        return String(failure)
      }
    },
    { text, theme: theme === 'dark' ? 'dark' : 'default' },
  )
}

/** Whether a picture can be shown as one. GitHub's readers get it as a file, read as XML, which forgives none of what HTML does. */
function readable(picture: string): boolean {
  const root = new DOMParser().parseFromString(picture, 'image/svg+xml').documentElement
  return root.namespaceURI === 'http://www.w3.org/2000/svg' && root.querySelector('parsererror') === null
}

/** The texts of the page's picture that are not where they should be. */
function misplacedTexts(slack: number): string[] {
  const picture = document.querySelector('svg')
  if (picture === null) return ['there is no picture in it']
  const inside = (box: DOMRect, outer: DOMRect) =>
    box.left >= outer.left - slack &&
    box.right <= outer.right + slack &&
    box.top >= outer.top - slack &&
    box.bottom <= outer.bottom + slack
  const texts = [...picture.querySelectorAll('text')]
    .map((element) => ({ element, says: `"${element.textContent.trim()}"`, box: element.getBoundingClientRect() }))
    .filter(({ box }) => box.width > 0)
  const canvas = picture.getBoundingClientRect()
  return texts.flatMap(({ element, says, box }, index) => {
    const others = texts.slice(index + 1).filter((other) => {
      const across = Math.min(box.right, other.box.right) - Math.max(box.left, other.box.left)
      const down = Math.min(box.bottom, other.box.bottom) - Math.max(box.top, other.box.top)
      return across > slack && down > slack
    })
    const frame = element.closest('g.box')?.querySelector('rect')?.getBoundingClientRect()
    return [
      ...(inside(box, canvas) ? [] : [`${says} comes out of the canvas`]),
      ...(frame === undefined || inside(box, frame) ? [] : [`${says} comes out of its box`]),
      ...others.map((other) => `${says} lies on ${other.says}`),
    ]
  })
}

test.describe('the documents', () => {
  for (const theme of THEMES) {
    test(`every diagram can be drawn, in the ${theme} theme`, async ({ page }) => {
      await page.addScriptTag({ path: MERMAID })
      const diagrams = documentsThatEndIn('.md').flatMap(diagramsOf)
      const findings: string[] = []
      for (const { where, text } of diagrams) {
        const drawn = await draw(page, text, theme)
        if (typeof drawn === 'string') findings.push(`${where}: ${drawn}`)
        else if (drawn > WIDEST) findings.push(`${where}: ${drawn.toFixed(0)} pixels wide, over ${String(WIDEST)}`)
      }
      expect(diagrams.length, 'the diagrams of the documents').toBeGreaterThan(0)
      expect(findings).toEqual([])
    })

    test(`no text of a drawing or a chart is out of its place, in the ${theme} theme`, async ({ page }) => {
      await page.emulateMedia({ colorScheme: theme })
      const pictures = documentsThatEndIn('.svg')
      const findings: string[] = []
      for (const file of pictures) {
        const picture = readFileSync(join(REPOSITORY, file), 'utf8')
        if (!(await page.evaluate(readable, picture))) findings.push(`${file}: it cannot be shown as a picture`)
        await page.setContent(`<style>body { margin: 0 } text { ${DRAWN} }</style>${picture}`)
        const misplaced = await page.evaluate(misplacedTexts, SLACK)
        findings.push(...misplaced.map((finding) => `${file}: ${finding}`))
      }
      expect(pictures.length, 'the drawings and the charts').toBeGreaterThan(0)
      expect(findings).toEqual([])
    })
  }
})
