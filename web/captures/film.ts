import { createHash } from 'node:crypto'
import { mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { expect, type Locator, type Page } from '@playwright/test'
import { FOLDER, LANGUAGE, TEXTS, type Title } from './run'
import { steady } from './stage'

/** The part of the window that a film shows, and the height of the band under it with the titles, in pixels of the page. */
export interface Frame {
  left: number
  width: number
  height: number
  band: number
}

interface Place {
  x: number
  y: number
}

/** What is drawn over a page: the band and, over the panel, the pointer, with a ring around it while it clicks. */
interface Over {
  frame: Frame
  title: Title
  notice: string
  pointer: (Place & { ring: number }) | null
}

/**
 * Runs in the page. Draws the pointer, which is not in a picture of the page, and the band with the title, over everything else,
 * dialogs included; neither of them takes a click. It answers whether the words fit in the band.
 */
function drawOver({ frame, title, notice, pointer }: Over): boolean {
  const make = (style: Record<string, string>, ...inside: (Node | string)[]) => {
    const element = document.createElement('div')
    Object.assign(element.style, style)
    element.append(...inside)
    return element
  }
  const draw = (tag: string, attributes: Record<string, string>, ...inside: Node[]) => {
    const element = document.createElementNS('http://www.w3.org/2000/svg', tag)
    Object.entries(attributes).forEach(([name, value]) => {
      element.setAttribute(name, value)
    })
    element.append(...inside)
    return element
  }
  const band = make(
    {
      position: 'absolute',
      left: `${String(frame.left)}px`,
      top: `${String(frame.height)}px`,
      width: `${String(frame.width)}px`,
      height: `${String(frame.band)}px`,
      boxSizing: 'border-box',
      padding: '0 28px',
      display: 'flex',
      alignItems: 'center',
      justifyContent: 'space-between',
      gap: '28px',
      whiteSpace: 'nowrap',
      background: '#262626',
      fontFamily: 'sans-serif',
    },
    make(
      { flexShrink: '0' },
      make({ font: 'bold 25px/1.3 sans-serif', color: '#ffffff' }, title.title),
      ...(title.line === '' ? [] : [make({ font: '19px/1.3 sans-serif', color: '#d4d4d4' }, title.line)]),
    ),
    make({ flexShrink: '0', font: '15px/1.3 sans-serif', color: '#a3a3a3' }, notice),
  )
  const over = make(
    {
      position: 'fixed',
      inset: '0',
      width: '100vw',
      height: '100vh',
      maxWidth: 'none',
      maxHeight: 'none',
      margin: '0',
      padding: '0',
      border: '0',
      overflow: 'hidden',
      background: 'transparent',
      pointerEvents: 'none',
    },
    band,
  )
  if (pointer !== null) {
    const arrow = draw(
      'svg',
      { width: '48', height: '48', viewBox: '-24 -24 48 48', overflow: 'visible' },
      draw('circle', { r: String(20 * pointer.ring), fill: '#2563eb', 'fill-opacity': '0.35' }),
      draw('path', {
        d: 'M0 0V18L4.4 14 7.4 21 10.8 19.5 7.8 12.7H13.6Z',
        fill: '#171717',
        stroke: '#ffffff',
        'stroke-width': '1.6',
        'stroke-linejoin': 'round',
      }),
    )
    over.append(
      make({ position: 'absolute', left: `${String(pointer.x - 24)}px`, top: `${String(pointer.y - 24)}px` }, arrow),
    )
  }
  // What the band hides of the window is left free at the end of the page, beside the menu, which stays where it is: everything can
  // be scrolled into sight.
  const content = document.querySelector('main') ?? document.body
  content.style.paddingBottom = `${String(frame.band)}px`
  document.getElementById('over')?.remove()
  over.id = 'over'
  over.popover = 'manual'
  document.documentElement.append(over)
  over.showPopover()
  return band.scrollWidth <= band.clientWidth
}

/** A picture of a film, for how many frames it is there, and the words that are on it. */
interface Shot {
  picture: string
  frames: number
  words: string[]
}

/** How long words that were not there before need, in seconds, at seventeen letters a second and half a second to see them. */
function toRead(words: string[]): number {
  return words.length === 0 ? 0 : 0.5 + words.join(' ').length / 17
}

/** From nothing to one in so many steps, slower at both ends. */
function eased(steps: number): number[] {
  return Array.from({ length: steps }, (_, step) => (1 - Math.cos((Math.PI * (step + 1)) / steps)) / 2)
}

/**
 * A film of the panel, made of pictures. The script moves the pointer, clicks and types as a person does, and the panel answers;
 * but each picture is there for as long as the script says, whatever the time the panel took: two runs make the same film.
 */
export class Film {
  readonly #panel: Page
  readonly #scene: string
  readonly #frame: Frame
  readonly #rate: number
  readonly #folder: string
  readonly #shots: Shot[] = []
  #title: Title = { title: '', line: '' }
  #pointer: Place
  /** Where the cards and the drawings are shown: never over the panel. */
  #slides: Page | undefined

  constructor(panel: Page, scene: string, frame: Frame, rate: number) {
    this.#panel = panel
    this.#scene = scene
    this.#frame = frame
    this.#rate = rate
    this.#folder = join(FOLDER, scene)
    this.#pointer = { x: frame.left + Math.round(frame.width * 0.6), y: Math.round(frame.height * 0.6) }
    rmSync(this.#folder, { recursive: true, force: true })
    mkdirSync(this.#folder, { recursive: true })
  }

  /** What is written in the band from here on, by its name among the film's texts. */
  title(name: string): void {
    const title = TEXTS.films[this.#scene]?.[name]
    if (title === undefined) {
      throw new Error(`The film ${this.#scene} has no title “${name}” in ${LANGUAGE}`)
    }
    this.#title = title
  }

  /** Shows the panel as it is, for so many seconds, with these elements whole in sight. */
  async hold(seconds: number, ...shown: Locator[]): Promise<void> {
    for (const element of shown) {
      await this.#boxOf(element)
    }
    await this.#film(Math.round(seconds * this.#rate))
  }

  /** Takes the pointer to an element, and clicks on it. */
  async click(element: Locator): Promise<void> {
    await expect(element).toBeEnabled()
    const from = this.#pointer
    const box = await this.#boxOf(element)
    const to = { x: Math.round(box.x + box.width / 2), y: Math.round(box.y + box.height / 2) }
    for (const way of eased(Math.round(this.#rate * 0.5))) {
      this.#pointer = { x: Math.round(from.x + (to.x - from.x) * way), y: Math.round(from.y + (to.y - from.y) * way) }
      await this.#panel.mouse.move(this.#pointer.x, this.#pointer.y)
      await this.#film(1)
    }
    for (const ring of [0.4, 0.8, 1]) {
      await this.#film(Math.round(this.#rate / 15), ring)
    }
    await this.#panel.mouse.click(to.x, to.y)
  }

  /** Scrolls until an element is at the top of what is seen; or, for a cut, is there at once. */
  async scroll(element: Locator, how: 'little by little' | 'at once' = 'little by little'): Promise<void> {
    const { from, to } = await element.evaluate((node) => {
      const last = document.documentElement.scrollHeight - window.innerHeight
      const top = window.scrollY + node.getBoundingClientRect().top - 24
      return { from: window.scrollY, to: Math.max(0, Math.min(last, top)) }
    })
    for (const way of how === 'at once' ? [1] : eased(Math.round(this.#rate * 0.8))) {
      await this.#panel.evaluate(
        (top) => {
          window.scrollTo(0, top)
        },
        Math.round(from + (to - from) * way),
      )
      if (how === 'little by little') {
        await this.#film(1)
      }
    }
  }

  /** Shows a page with words alone, by its name among the cards. */
  async card(name: string, seconds: number): Promise<void> {
    const card = TEXTS.cards[name]
    if (card === undefined) {
      throw new Error(`There is no card “${name}” in ${LANGUAGE}`)
    }
    const { title, line, notes } = card
    const write = (tag: string, words: string) =>
      `<${tag}>${words.replace(/[&<]/g, (sign) => `&#${String(sign.charCodeAt(0))};`)}</${tag}>`
    const page = await this.#slide(
      [write('h1', title), write('p', line), ...notes.map((one) => write('small', one))].join(''),
    )
    await this.#shoot(page, Math.round(seconds * this.#rate), [title, line, ...notes])
  }

  /** Shows a drawing or a chart of the documents, in the film's language (docs/es has the Spanish), with the title in the band. */
  async drawing(file: string, seconds: number): Promise<void> {
    const documents = LANGUAGE === 'en' ? '../../docs' : `../../docs/${LANGUAGE}`
    const svg = readFileSync(join(import.meta.dirname, documents, file)).toString('base64')
    const page = await this.#slide(`<img alt="" src="data:image/svg+xml;base64,${svg}">`)
    await page.locator('img').evaluate((image: HTMLImageElement) => image.decode())
    await this.#over(page, null)
    await this.#shoot(page, Math.round(seconds * this.#rate), this.#words())
  }

  /**
   * Ends the film: checks that its words are there for long enough to be read, and lists its pictures for the program that makes
   * the film, and a picture of each part of it, with the second where it is, for the measures that come after.
   */
  end(): void {
    const parts: (Shot & { longest: number; middle: number })[] = []
    let from = 0
    for (const { picture, frames, words } of this.#shots) {
      const last = parts.at(-1)
      const middle = from + frames / 2
      if (last === undefined || last.words.join('\n') !== words.join('\n')) {
        parts.push({ picture, frames, words, longest: frames, middle })
      } else {
        last.frames += frames
        Object.assign(last, frames > last.longest ? { picture, longest: frames, middle } : {})
      }
      from += frames
    }
    const tooFast = parts.flatMap(({ words, frames }, index) => {
      const fresh = words.filter((text) => text !== '' && parts[index - 1]?.words.includes(text) !== true)
      return frames / this.#rate < toRead(fresh) ? [{ fresh, seconds: frames / this.#rate, needs: toRead(fresh) }] : []
    })
    expect(tooFast, 'words that go away before they can be read').toEqual([])
    const pictures = this.#shots.map(
      ({ picture, frames }) =>
        `file ${picture}\noption framerate ${String(this.#rate)}\nduration ${(frames / this.#rate).toFixed(4)}\n`,
    )
    const measured = parts.map(({ picture, frames, words, middle }) =>
      [
        (middle / this.#rate).toFixed(4),
        picture,
        (frames / this.#rate).toFixed(2),
        words.filter(Boolean).join(' / '),
      ].join('\t'),
    )
    writeFileSync(join(this.#folder, 'pictures.txt'), `ffconcat version 1.0\n${pictures.join('')}`)
    writeFileSync(join(this.#folder, 'parts.txt'), `${measured.join('\n')}\n`)
  }

  #words(): string[] {
    return [this.#title.title, this.#title.line]
  }

  /** Where an element is: whole, in the part of the window that the film shows. */
  async #boxOf(element: Locator): Promise<Place & { width: number; height: number }> {
    await expect(element).toBeVisible()
    const box = (await element.boundingBox()) ?? { x: -1, y: -1, width: 0, height: 0 }
    const { left, width, height } = this.#frame
    const whole = box.x >= left && box.y >= 0 && box.x + box.width <= left + width && box.y + box.height <= height
    expect(whole, `${String(element)} is whole in what the film shows: ${JSON.stringify(box)}`).toBe(true)
    return box
  }

  async #film(frames: number, ring = 0): Promise<void> {
    await steady(this.#panel)
    await this.#over(this.#panel, { ...this.#pointer, ring })
    await this.#shoot(this.#panel, frames, this.#words())
  }

  async #over(page: Page, pointer: Over['pointer']): Promise<void> {
    const over: Over = { frame: this.#frame, title: this.#title, notice: TEXTS.notice, pointer }
    expect(await page.evaluate(drawOver, over), `“${this.#words().join(' ')}” fits in its band`).toBe(true)
  }

  async #slide(body: string): Promise<Page> {
    const { width, height, band } = this.#frame
    const words = !body.startsWith('<img')
    this.#slides ??= await this.#panel.context().newPage()
    await this.#slides.setContent(`<!doctype html><style>
      body { margin: 0; box-sizing: border-box; width: ${String(width)}px; height: ${String(words ? height + band : height)}px;
        display: flex; flex-direction: column; align-items: center; justify-content: center; overflow: hidden;
        background: #ffffff; color: #171717; font-family: sans-serif }
      h1 { margin: 0 0 20px; font-size: 64px }
      p { margin: 0 0 56px; font-size: 30px; color: #404040 }
      small { margin: 0 0 12px; font-size: 24px; color: #525252 }
      img { width: ${String(width - 80)}px; height: ${String(height - 48)}px; object-fit: contain }
    </style>${body}`)
    return this.#slides
  }

  async #shoot(page: Page, frames: number, words: string[]): Promise<void> {
    const { left, width, height, band } = this.#frame
    const png = await page.screenshot({ clip: { x: left, y: 0, width, height: height + band } })
    const picture = `${createHash('sha256').update(png).digest('hex').slice(0, 16)}.png`
    const last = this.#shots.at(-1)
    if (last?.picture === picture) {
      last.frames += frames
    } else {
      writeFileSync(join(this.#folder, picture), png)
      this.#shots.push({ picture, frames, words })
    }
  }
}
