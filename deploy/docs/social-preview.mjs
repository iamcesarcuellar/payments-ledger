// The social preview (ADR 304): the picture that a link to the repository shows, 1280 × 640 and in English, drawn from the
// product's name, the front page's first sentence and four words the front page says. Plain Node, no package and no font
// file: the letters are lines and arcs of a circle of this file's own, and each pixel comes from plain arithmetic, so the
// same picture comes out on any machine. From the repository's root.
//   node deploy/docs/social-preview.mjs           writes docs/social-preview.png, unless the one there has the same pixels;
//   node deploy/docs/social-preview.mjs --check   writes nothing, and fails when docs/social-preview.png is not a PNG of
//                                                 1280 × 640 under 1 MB with the pixels this draws.
// Either way it fails when a text leaves the picture's safe area or touches another, could not be read in a link's card, or
// says what the front page does not. GitHub takes the picture by hand, in the repository's settings: it has no API for it.
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { crc32, deflateSync, inflateSync } from 'node:zlib'
import { read, report } from './documents.mjs'

const FILE = 'docs/social-preview.png'
const FRONT_PAGE = 'README.md'
const WIDTH = 1280
const HEIGHT = 640
const HEAVIEST = 1_000_000
// A link's card shows the picture some 400 pixels wide: there, the smallest letters keep at least this height.
const CARD_WIDTH = 400
const SMALLEST_X_HEIGHT = 5
// Where the texts stay, away from the edges that a card may crop.
const SAFE = { left: 72, top: 56, right: WIDTH - 72, bottom: HEIGHT - 56 }

// What it says: the name, the front page's first sentence in two lines, and four of its words, as the repository's topics.
const NAME = 'payments-ledger'
const SENTENCE = ['A ledger and payments engine for a wallet', 'or a marketplace in Colombia.']
const WORDS = ['java', 'postgresql', 'kafka', 'react']

// The panel's colors (web/src/index.css) in sRGB: its grays and its one accent.
const COLOR = {
  background: [250, 250, 250], // neutral-50
  band: [52, 99, 166], // accent-600
  name: [23, 23, 23], // neutral-900
  sentence: [64, 64, 64], // neutral-700
  word: [40, 82, 142], // accent-700
  chip: [239, 246, 255], // accent-50
  chipEdge: [191, 208, 234],
}
// Each text's size (pixels to the em), the width of its strokes and the space added between its letters, in units.
const STYLE = {
  name: { size: 120, weight: 116, tracking: -10, color: COLOR.name },
  sentence: { size: 52, weight: 80, tracking: 0, color: COLOR.sentence },
  word: { size: 40, weight: 92, tracking: 10, color: COLOR.word },
}
const BAND = 20
const LEFT = 104
const LEADING = 72
const GAP_AFTER_NAME = 40
const GAP_BEFORE_WORDS = 52
const CHIP = { height: 68, padding: 24, gap: 16, radius: 34, edge: 2 }

// --- the letters ------------------------------------------------------------------------------------------------------------
// A thousand units to the em, y up from the baseline. A letter is strokes, lines and arcs of a circle drawn with round ends,
// and dots; with half-width h, a stroke keeps its outside on the lines: the x-height, the cap height, the ascender and the
// descender. left and right are the room beside the letter's ink.
const X = 520
const CAP = 720
const ASC = 760
const DESC = -240
const R = X / 2 // the outside radius of a bowl
const SPACE = 250

const line = (x1, y1, x2, y2) => ({ kind: 'line', x1, y1, x2, y2 })
// Degrees, counterclockwise when to is above from.
const arc = (cx, cy, r, from, to) => ({ kind: 'arc', cx, cy, r, from, to })
const dot = (x, y, r) => ({ kind: 'dot', x, y, r })
const polyline = (...points) => points.slice(1).map(([x, y], i) => line(points[i][0], points[i][1], x, y))
const bowl = (h) => arc(R, R, R - h, 0, 360)

const LETTERS = {
  a: (h) => ({ strokes: [bowl(h), line(2 * R - h, X - h, 2 * R - h, h)], left: 40, right: 60 }),
  b: (h) => ({ strokes: [bowl(h), line(h, ASC - h, h, h)], left: 60, right: 40 }),
  c: (h) => ({ strokes: [arc(R, R, R - h, 50, 310)], left: 40, right: 30 }),
  d: (h) => ({ strokes: [bowl(h), line(2 * R - h, ASC - h, 2 * R - h, h)], left: 40, right: 60 }),
  e: (h) => ({ strokes: [arc(R, R, R - h, 0, 320), line(h, R, 2 * R - h, R)], left: 40, right: 35 }),
  f: (h) => {
    const r = 110
    const top = ASC - h - r
    return { strokes: [line(130, h, 130, top), arc(130 + r, top, r, 180, 40), line(h, X - h, 260 - h, X - h)], left: 30, right: 0 }
  },
  g: (h) => ({
    strokes: [bowl(h), line(2 * R - h, X - h, 2 * R - h, DESC + R), arc(R, DESC + R, R - h, 0, -150)],
    left: 40,
    right: 60,
  }),
  i: (h) => ({ strokes: [line(h, X - h, h, h), dot(h, X + 150, 1.15 * h)], left: 60, right: 60 }),
  j: (h) => ({ strokes: [line(170, X - h, 170, -40), arc(50, -40, 120, 0, -160), dot(170, X + 150, 1.15 * h)], left: -70, right: 60 }),
  k: (h) => {
    const from = [h, 175]
    const to = [400, X - h]
    const joint = [from[0] + 0.36 * (to[0] - from[0]), from[1] + 0.36 * (to[1] - from[1])]
    return { strokes: [line(h, ASC - h, h, h), line(...from, ...to), line(...joint, 420, h)], left: 60, right: 25 }
  },
  l: (h) => ({ strokes: [line(h, ASC - h, h, h)], left: 60, right: 60 }),
  m: (h) => {
    const r = (360 - h) / 2
    const y = X - h - r
    return {
      strokes: [line(h, X - h, h, h), arc(h + r, y, r, 180, 0), line(360, y, 360, h), arc(360 + r, y, r, 180, 0), line(720 - h, y, 720 - h, h)],
      left: 60,
      right: 60,
    }
  },
  n: (h) => {
    const r = 230 - h
    const y = X - h - r
    return { strokes: [line(h, X - h, h, h), arc(230, y, r, 180, 0), line(460 - h, y, 460 - h, h)], left: 60, right: 60 }
  },
  o: (h) => ({ strokes: [bowl(h)], left: 40, right: 40 }),
  p: (h) => ({ strokes: [bowl(h), line(h, X - h, h, DESC + h)], left: 60, right: 40 }),
  q: (h) => ({ strokes: [bowl(h), line(2 * R - h, X - h, 2 * R - h, DESC + h)], left: 40, right: 60 }),
  r: (h) => ({ strokes: [line(h, X - h, h, h), arc(h + 170, X - h - 170, 170, 180, 50)], left: 60, right: 10 }),
  s: (h) => {
    const top = ((X - 2 * h) / 2) * 0.47
    const bottom = (X - 2 * h) / 2 - top
    return { strokes: [arc(top + h, X - h - top, top, 35, 270), arc(top + h, h + bottom, bottom, 90, -145)], left: 40, right: 40 }
  },
  t: (h) => ({ strokes: [line(130, ASC - 80 - h, 130, h), line(h, X - h, 260 - h, X - h)], left: 30, right: 30 }),
  v: (h) => ({ strokes: polyline([h, X - h], [240, h], [480 - h, X - h]), left: 25, right: 25 }),
  w: (h) => ({ strokes: polyline([h, X - h], [175, h], [350, X - h], [525, h], [700 - h, X - h]), left: 25, right: 25 }),
  y: (h) => {
    const top = [480 - h, X - h]
    const t = (DESC + h - top[1]) / (h - top[1])
    return { strokes: [line(h, X - h, 240, h), line(...top, top[0] + t * (240 - top[0]), DESC + h)], left: 25, right: 25 }
  },
  A: (h) => {
    const apex = [320, CAP - h]
    const t = (apex[1] - 230) / (apex[1] - h)
    return {
      strokes: [...polyline([h, h], apex, [640 - h, h]), line(320 + t * (h - 320), 230, 320 + t * (320 - h), 230)],
      left: 20,
      right: 20,
    }
  },
  C: (h) => ({ strokes: [arc(CAP / 2, CAP / 2, CAP / 2 - h, 45, 315)], left: 40, right: 30 }),
  '-': (h) => ({ strokes: [line(h, 250, 220 - h, 250)], left: 40, right: 40 }),
  '.': (h) => ({ strokes: [dot(1.2 * h, 1.2 * h, 1.2 * h)], left: 50, right: 50 }),
}

// --- strokes in pixels --------------------------------------------------------------------------------------------------------
const TURN = 2 * Math.PI
const RADIANS = Math.PI / 180
const clamp = (value) => (value < 0 ? 0 : value > 1 ? 1 : value)
const length = (x, y) => Math.sqrt(x * x + y * y)

/** Whether an arc passes through an angle, in radians. */
function within(stroke, angle) {
  if (Math.abs(stroke.sweep) >= TURN) return true
  const along = stroke.sweep >= 0 ? angle - stroke.start : stroke.start - angle
  return ((along % TURN) + TURN) % TURN <= Math.abs(stroke.sweep)
}

/** A stroke in pixels, from a letter's: its origin at (x, baseline), y down, with its half-width. */
function inPixels(stroke, x, baseline, scale, half) {
  if (stroke.kind === 'line') {
    return { kind: 'line', x1: x + stroke.x1 * scale, y1: baseline - stroke.y1 * scale, x2: x + stroke.x2 * scale, y2: baseline - stroke.y2 * scale, half }
  }
  if (stroke.kind === 'dot') return { kind: 'dot', x: x + stroke.x * scale, y: baseline - stroke.y * scale, r: stroke.r * scale }
  const drawn = { kind: 'arc', cx: x + stroke.cx * scale, cy: baseline - stroke.cy * scale, r: stroke.r * scale, half }
  // y goes down in pixels: an arc's angles turn the other way.
  drawn.start = -stroke.from * RADIANS
  drawn.sweep = -(stroke.to - stroke.from) * RADIANS
  drawn.ends = [drawn.start, drawn.start + drawn.sweep].map((angle) => [drawn.cx + drawn.r * Math.cos(angle), drawn.cy + drawn.r * Math.sin(angle)])
  return drawn
}

/** A stroke's ink: the smallest box that holds it. */
function extent(stroke) {
  if (stroke.kind === 'dot') return { left: stroke.x - stroke.r, right: stroke.x + stroke.r, top: stroke.y - stroke.r, bottom: stroke.y + stroke.r }
  const points =
    stroke.kind === 'line'
      ? [[stroke.x1, stroke.y1], [stroke.x2, stroke.y2]]
      : [
          ...stroke.ends,
          ...[0, 1, 2, 3]
            .map((quarter) => (quarter * TURN) / 4)
            .filter((angle) => within(stroke, angle))
            .map((angle) => [stroke.cx + stroke.r * Math.cos(angle), stroke.cy + stroke.r * Math.sin(angle)]),
        ]
  const xs = points.map(([x]) => x)
  const ys = points.map(([, y]) => y)
  return { left: Math.min(...xs) - stroke.half, right: Math.max(...xs) + stroke.half, top: Math.min(...ys) - stroke.half, bottom: Math.max(...ys) + stroke.half }
}

const union = (boxes) => ({
  left: Math.min(...boxes.map((box) => box.left)),
  right: Math.max(...boxes.map((box) => box.right)),
  top: Math.min(...boxes.map((box) => box.top)),
  bottom: Math.max(...boxes.map((box) => box.bottom)),
})

/** How much of the pixel whose center is (x, y) a stroke covers: a ramp one pixel wide across its edge. */
function cover(stroke, x, y) {
  if (stroke.kind === 'dot') return clamp(stroke.r + 0.5 - length(x - stroke.x, y - stroke.y))
  let away
  if (stroke.kind === 'line') {
    const dx = stroke.x2 - stroke.x1
    const dy = stroke.y2 - stroke.y1
    const squared = dx * dx + dy * dy
    const t = squared === 0 ? 0 : clamp(((x - stroke.x1) * dx + (y - stroke.y1) * dy) / squared)
    away = length(x - (stroke.x1 + t * dx), y - (stroke.y1 + t * dy))
  } else if (within(stroke, Math.atan2(y - stroke.cy, x - stroke.cx))) {
    away = Math.abs(length(x - stroke.cx, y - stroke.cy) - stroke.r)
  } else {
    away = Math.min(...stroke.ends.map(([ex, ey]) => length(x - ex, y - ey)))
  }
  return clamp(stroke.half + 0.5 - away)
}

/** A line of text with its pen at (x, baseline): its strokes in pixels and its ink's box. */
function layout(text, style, x, baseline) {
  const scale = style.size / 1000
  const h = style.weight / 2
  const strokes = []
  let pen = x
  for (const character of text) {
    if (character === ' ') {
      pen += (SPACE + style.tracking) * scale
      continue
    }
    if (!LETTERS[character]) throw new Error(`there is no letter "${character}" to draw`)
    const letter = LETTERS[character](h)
    const ink = union(letter.strokes.map((stroke) => extent(inPixels(stroke, 0, 0, 1, h))))
    const shift = letter.left - ink.left
    for (const stroke of letter.strokes) strokes.push(inPixels(stroke, pen + shift * scale, baseline, scale, h * scale))
    pen += (letter.left + ink.right - ink.left + letter.right + style.tracking) * scale
  }
  return { text, style, strokes, box: union(strokes.map(extent)) }
}

/** The same line, moved so that its ink starts at x. */
const placed = (text, style, x, baseline) => {
  const measured = layout(text, style, 0, baseline)
  return layout(text, style, x - measured.box.left, baseline)
}

// --- the picture -------------------------------------------------------------------------------------------------------------
function blank() {
  const canvas = new Float64Array(WIDTH * HEIGHT * 3)
  for (let i = 0; i < WIDTH * HEIGHT; i += 1) canvas.set(COLOR.background, i * 3)
  return canvas
}

function blend(canvas, pixel, color, alpha) {
  if (alpha <= 0) return
  for (let channel = 0; channel < 3; channel += 1) {
    const at = pixel * 3 + channel
    canvas[at] += (color[channel] - canvas[at]) * alpha
  }
}

const rows = (box) => [Math.max(0, Math.floor(box.top) - 1), Math.min(HEIGHT - 1, Math.ceil(box.bottom) + 1)]
const columns = (box) => [Math.max(0, Math.floor(box.left) - 1), Math.min(WIDTH - 1, Math.ceil(box.right) + 1)]

/** A text's strokes, as one shape: where they cross, a pixel is covered once. */
function paint(canvas, run) {
  const covered = new Map()
  for (const stroke of run.strokes) {
    const box = extent(stroke)
    const [top, bottom] = rows(box)
    const [left, right] = columns(box)
    for (let y = top; y <= bottom; y += 1) {
      for (let x = left; x <= right; x += 1) {
        const amount = cover(stroke, x + 0.5, y + 0.5)
        const pixel = y * WIDTH + x
        if (amount > (covered.get(pixel) ?? 0)) covered.set(pixel, amount)
      }
    }
  }
  for (const [pixel, amount] of covered) blend(canvas, pixel, run.style.color, amount)
}

/** A chip: a rounded box with its edge, filled. */
function chip(canvas, box) {
  const cx = (box.left + box.right) / 2
  const cy = (box.top + box.bottom) / 2
  const hx = (box.right - box.left) / 2 - CHIP.radius
  const hy = (box.bottom - box.top) / 2 - CHIP.radius
  const [top, bottom] = rows(box)
  const [left, right] = columns(box)
  for (let y = top; y <= bottom; y += 1) {
    for (let x = left; x <= right; x += 1) {
      const qx = Math.abs(x + 0.5 - cx) - hx
      const qy = Math.abs(y + 0.5 - cy) - hy
      const outside = length(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - CHIP.radius
      blend(canvas, y * WIDTH + x, COLOR.chipEdge, clamp(0.5 - outside))
      blend(canvas, y * WIDTH + x, COLOR.chip, clamp(0.5 - outside - CHIP.edge))
    }
  }
}

/** Where everything goes: the name, the sentence and the chips of the words, as one block in the middle of the height. */
function composition() {
  const ascent = (style) => (ASC * style.size) / 1000
  const descent = (style) => (-DESC * style.size) / 1000
  const height =
    ascent(STYLE.name) + descent(STYLE.name) + GAP_AFTER_NAME + ascent(STYLE.sentence) + LEADING * (SENTENCE.length - 1) +
    descent(STYLE.sentence) + GAP_BEFORE_WORDS + CHIP.height
  const top = Math.round((HEIGHT - height) / 2)
  const nameBaseline = Math.round(top + ascent(STYLE.name))
  const firstLine = Math.round(nameBaseline + descent(STYLE.name) + GAP_AFTER_NAME + ascent(STYLE.sentence))
  const chipsTop = Math.round(firstLine + LEADING * (SENTENCE.length - 1) + descent(STYLE.sentence) + GAP_BEFORE_WORDS)
  const runs = [
    placed(NAME, STYLE.name, LEFT, nameBaseline),
    ...SENTENCE.map((text, index) => placed(text, STYLE.sentence, LEFT, firstLine + LEADING * index)),
  ]
  // A word's x-height sits in the middle of its chip.
  const wordBaseline = Math.round(chipsTop + CHIP.height / 2 + (X * STYLE.word.size) / 2000)
  const chips = []
  let x = LEFT
  for (const word of WORDS) {
    const run = placed(word, STYLE.word, x + CHIP.padding, wordBaseline)
    const box = { left: x, right: Math.round(run.box.right + CHIP.padding), top: chipsTop, bottom: chipsTop + CHIP.height }
    chips.push({ box, run })
    x = box.right + CHIP.gap
  }
  return { runs, chips }
}

/** What would make the picture wrong to show: a text out of its place, too small in a card, or not the front page's. */
function faults(root, { runs, chips }) {
  const found = []
  const inside = (box, frame, margin = 0) =>
    box.left >= frame.left + margin && box.right <= frame.right - margin && box.top >= frame.top + margin && box.bottom <= frame.bottom - margin
  const apart = (one, other) => one.right <= other.left || other.right <= one.left || one.bottom <= other.top || other.bottom <= one.top
  const blocks = [...runs.map((run) => ({ what: `"${run.text}"`, box: run.box })), { what: 'the words', box: union(chips.map((one) => one.box)) }]
  for (const block of blocks) if (!inside(block.box, SAFE)) found.push(`${block.what} leaves the safe area`)
  blocks.forEach((block, index) => {
    for (const other of blocks.slice(index + 1)) if (!apart(block.box, other.box)) found.push(`${block.what} touches ${other.what}`)
  })
  for (const { box, run } of chips) if (!inside(run.box, box, CHIP.edge + 4)) found.push(`"${run.text}" does not fit in its chip`)
  for (const style of Object.values(STYLE)) {
    const xHeight = (((X * style.size) / 1000) * CARD_WIDTH) / WIDTH
    if (xHeight < SMALLEST_X_HEIGHT) found.push(`letters of ${style.size} pixels are ${xHeight.toFixed(1)} high in a card ${CARD_WIDTH} wide`)
  }
  const front = read(root, FRONT_PAGE)
  const flat = front.replace(/\s+/g, ' ')
  if (!front.startsWith(`# ${NAME}\n`)) found.push(`the front page is not titled ${NAME}`)
  if (!flat.includes(SENTENCE.join(' '))) found.push(`the front page does not say "${SENTENCE.join(' ')}"`)
  for (const word of WORDS) if (!new RegExp(`\\b${word}\\b`, 'i').test(flat)) found.push(`the front page does not say "${word}"`)
  return found
}

/** The picture: its pixels, three bytes each, and what is wrong with it. */
export function drawn(root) {
  const placement = composition()
  const canvas = blank()
  for (let y = 0; y < HEIGHT; y += 1) for (let x = 0; x < BAND; x += 1) blend(canvas, y * WIDTH + x, COLOR.band, 1)
  for (const run of placement.runs) paint(canvas, run)
  for (const { box, run } of placement.chips) {
    chip(canvas, box)
    paint(canvas, run)
  }
  const pixels = Buffer.alloc(WIDTH * HEIGHT * 3)
  for (let i = 0; i < pixels.length; i += 1) pixels[i] = Math.round(Math.min(255, Math.max(0, canvas[i])))
  return { pixels, found: faults(root, placement) }
}

// --- PNG ---------------------------------------------------------------------------------------------------------------------
const SIGNATURE = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10])

function predict(filter, a, b, c) {
  if (filter === 0) return 0
  if (filter === 1) return a
  if (filter === 2) return b
  if (filter === 3) return (a + b) >> 1
  if (filter === 4) {
    const p = a + b - c
    const pa = Math.abs(p - a)
    const pb = Math.abs(p - b)
    const pc = Math.abs(p - c)
    return pa <= pb && pa <= pc ? a : pb <= pc ? b : c
  }
  throw new Error(`a row with the filter ${filter}, which PNG does not have`)
}

/** The three neighbors PNG predicts a byte from: left, above and above-left. */
function neighbors(pixels, stride, row, i) {
  const at = row * stride + i
  return [i >= 3 ? pixels[at - 3] : 0, row > 0 ? pixels[at - stride] : 0, i >= 3 && row > 0 ? pixels[at - stride - 3] : 0]
}

function piece(type, body) {
  const head = Buffer.alloc(8)
  head.writeUInt32BE(body.length, 0)
  head.write(type, 4, 'latin1')
  const sum = Buffer.alloc(4)
  sum.writeUInt32BE(crc32(Buffer.concat([head.subarray(4), body])), 0)
  return Buffer.concat([head, body, sum])
}

/** A PNG of 8-bit RGB, each row with the filter that leaves its bytes smallest, as PNG's own advice goes. */
function encoded(pixels) {
  const stride = WIDTH * 3
  const raw = Buffer.alloc((stride + 1) * HEIGHT)
  const trial = Buffer.alloc(stride)
  for (let row = 0; row < HEIGHT; row += 1) {
    let best = Infinity
    for (let filter = 0; filter <= 4; filter += 1) {
      let sum = 0
      for (let i = 0; i < stride; i += 1) {
        const value = (pixels[row * stride + i] - predict(filter, ...neighbors(pixels, stride, row, i))) & 255
        trial[i] = value
        sum += value < 128 ? value : 256 - value
      }
      if (sum < best) {
        best = sum
        raw[row * (stride + 1)] = filter
        trial.copy(raw, row * (stride + 1) + 1)
      }
    }
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(WIDTH, 0)
  header.writeUInt32BE(HEIGHT, 4)
  header[8] = 8
  header[9] = 2
  return Buffer.concat([SIGNATURE, piece('IHDR', header), piece('IDAT', deflateSync(raw, { level: 9 })), piece('IEND', Buffer.alloc(0))])
}

/** The pixels of a PNG of 8-bit RGB with no interlacing, or what keeps it from being one. */
function decoded(bytes) {
  if (bytes.length < 8 || !bytes.subarray(0, 8).equals(SIGNATURE)) return { wrong: 'it is not a PNG' }
  let header = null
  const data = []
  for (let at = 8; at + 8 <= bytes.length; ) {
    const size = bytes.readUInt32BE(at)
    const type = bytes.toString('latin1', at + 4, at + 8)
    const body = bytes.subarray(at + 8, at + 8 + size)
    if (type === 'IHDR') header = { width: body.readUInt32BE(0), height: body.readUInt32BE(4), depth: body[8], color: body[9], interlace: body[12] }
    if (type === 'IDAT') data.push(body)
    if (type === 'IEND') break
    at += 12 + size
  }
  if (!header) return { wrong: 'it has no header' }
  if (header.width !== WIDTH || header.height !== HEIGHT) return { wrong: `it is ${header.width} × ${header.height}, not ${WIDTH} × ${HEIGHT}` }
  if (header.depth !== 8 || header.color !== 2 || header.interlace !== 0) return { wrong: 'it is not 8-bit RGB without interlacing' }
  const stride = WIDTH * 3
  let raw
  try {
    raw = inflateSync(Buffer.concat(data))
  } catch (error) {
    return { wrong: `its data cannot be read: ${error.message}` }
  }
  if (raw.length !== (stride + 1) * HEIGHT) return { wrong: 'its data is not the size of its picture' }
  const pixels = Buffer.alloc(stride * HEIGHT)
  try {
    for (let row = 0; row < HEIGHT; row += 1) {
      const filter = raw[row * (stride + 1)]
      for (let i = 0; i < stride; i += 1) {
        pixels[row * stride + i] = (raw[row * (stride + 1) + 1 + i] + predict(filter, ...neighbors(pixels, stride, row, i))) & 255
      }
    }
  } catch (error) {
    return { wrong: error.message }
  }
  return { pixels }
}

/** What is wrong with the picture kept, against the one drawn. */
function kept(root, pixels) {
  const file = `${root}/${FILE}`
  if (!existsSync(file)) return [`${FILE} is missing: make social-preview writes it`]
  const bytes = readFileSync(file)
  const found = bytes.length >= HEAVIEST ? [`${FILE} weighs ${bytes.length} bytes, ${HEAVIEST} or more`] : []
  const picture = decoded(bytes)
  if (picture.wrong) return [...found, `${FILE}: ${picture.wrong}`]
  if (!picture.pixels.equals(pixels)) found.push(`${FILE} is not the picture that make social-preview draws`)
  return found
}

if (import.meta.main) {
  const { pixels, found } = drawn('.')
  if (process.argv.includes('--check') || found.length > 0) {
    report(`${FILE} is the picture that make social-preview draws, and says no more than the front page`, [...found, ...kept('.', pixels)])
  } else if (existsSync(FILE) && decoded(readFileSync(FILE)).pixels?.equals(pixels)) {
    console.log(`${FILE}: already the picture drawn, left as it is`)
  } else {
    const bytes = encoded(pixels)
    if (bytes.length >= HEAVIEST) report(FILE, [`it would weigh ${bytes.length} bytes, ${HEAVIEST} or more`])
    else {
      writeFileSync(FILE, bytes)
      console.log(`${FILE} is written: ${bytes.length} bytes`)
    }
  }
}
