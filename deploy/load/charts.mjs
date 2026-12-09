// The charts of the measures (deploy/load/document.mjs draws them): plain SVG, with a light and a dark form, one axis each,
// and every text inside its box. No package.

const WIDTH = 720
const ink = {
  light: { surface: '#ffffff', ink: '#191919', soft: '#666666', grid: '#e7e7e7', base: '#c2c2c2', series: ['#257de0', '#f47230', '#00b894'] },
  dark: { surface: '#191919', ink: '#efefef', soft: '#9c9c9c', grid: '#303030', base: '#474747', series: ['#338ced', '#e76624', '#00a888'] },
}
const rules = ({ surface, ink: text, soft, grid, base, series }) =>
  `.surface{fill:${surface}}.ink{fill:${text}}.soft{fill:${soft}}.grid{stroke:${grid}}.base{stroke:${base}}` +
  series.map((color, index) => `.line${index + 1}{stroke:${color}}.fill${index + 1}{fill:${color}}`).join('')
const style = `<style>text{font:12px system-ui,-apple-system,"Segoe UI",sans-serif}.title{font-size:15px;font-weight:600}${rules(ink.light)}@media(prefers-color-scheme:dark){${rules(ink.dark)}}</style>`

const escape = (text) => String(text).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
const number = (value) => Number(value.toFixed(2))
// The width a text takes, over a little: no font is measured here.
const wide = (text, size = 12) => String(text).length * size * 0.56

function text(x, y, content, { anchor = 'start', kind = 'ink', title = false } = {}) {
  const size = title ? 15 : 12
  const from = anchor === 'start' ? x : anchor === 'end' ? x - wide(content, size) : x - wide(content, size) / 2
  if (from < 0 || from + wide(content, size) > WIDTH) throw new Error(`A chart's text does not fit in it: "${content}"`)
  return `<text x="${number(x)}" y="${number(y)}" text-anchor="${anchor}" class="${kind}${title ? ' title' : ''}">${escape(content)}</text>`
}

function svg(height, title, description, parts) {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${WIDTH} ${height}" width="${WIDTH}" height="${height}" role="img"><title>${escape(title)}</title><desc>${escape(description)}</desc>${style}<rect class="surface" width="${WIDTH}" height="${height}" rx="6"/>\n${parts.join('\n')}\n</svg>\n`
}

/** A scale from a domain to pixels, linear or logarithmic, with the values its axis names. */
function scale([low, high], [from, to], log) {
  const at = log ? (value) => Math.log10(Math.max(value, low)) : (value) => value
  const place = (value) => from + ((at(value) - at(low)) / (at(high) - at(low))) * (to - from)
  const ticks = []
  if (log) {
    for (let value = low; value <= high; value *= 10) ticks.push(value)
  } else {
    const rough = (high - low) / 5
    const power = 10 ** Math.floor(Math.log10(rough))
    const step = [1, 2, 5, 10].map((factor) => factor * power).find((candidate) => candidate >= rough)
    for (let value = low; value <= high + step / 1000; value += step) ticks.push(Number(value.toFixed(6)))
  }
  return { place, ticks }
}

// The language the charts are written in, which deploy/load/document.mjs chooses: how a number is written, and the words that
// are the charts' own (ADR 282).
const LANGUAGES = {
  en: { locale: 'en-US', point: '.', seconds: 'seconds since the load began' },
  es: { locale: 'es-CO', point: ',', seconds: 'segundos desde que empezó la carga' },
}
let language = LANGUAGES.en
export function speak(code) {
  language = LANGUAGES[code]
}

const named = (value) => (Math.abs(value) >= 1000 ? value.toLocaleString(language.locale) : String(value).replace('.', language.point))

/** The names of the series, in a row under the title: for two or more. */
function legend(names, y) {
  let x = 24
  return names.map((name, index) => {
    const part = `<rect x="${x}" y="${y - 9}" width="10" height="10" rx="2" class="fill${index + 1}"/>${text(x + 16, y, name, { kind: 'soft' })}`
    x += 16 + wide(name) + 24
    return part
  })
}

/**
 * One plot of lines over one axis: the grid, the lines, and a name for each at its end unless a legend says them.
 * series: [{ name, points: [[x, y]...] }]; marks: [{ x, name }], vertical; limit: { y, name }, horizontal.
 */
function plot({ box, x, y, series, marks = [], limit, ends = true, dots = true }) {
  const [left, top, right, bottom] = box
  const across = scale(x.domain, [left, right])
  const up = scale(y.domain, [bottom, top], y.log)
  const parts = []
  for (const value of up.ticks) {
    const at = number(up.place(value))
    parts.push(`<line x1="${left}" x2="${right}" y1="${at}" y2="${at}" class="${value === up.ticks[0] ? 'base' : 'grid'}"/>`)
    parts.push(text(left - 8, at + 4, named(value), { anchor: 'end', kind: 'soft' }))
  }
  for (const value of x.ticks ?? across.ticks) parts.push(text(across.place(value), bottom + 18, named(value), { anchor: 'middle', kind: 'soft' }))
  if (x.name) parts.push(text((left + right) / 2, bottom + 36, x.name, { anchor: 'middle', kind: 'soft' }))
  if (y.name) parts.push(text(left, top - 10, y.name, { kind: 'soft' }))
  if (limit) {
    const at = number(up.place(limit.y))
    parts.push(`<line x1="${left}" x2="${right}" y1="${at}" y2="${at}" class="base" stroke-dasharray="4 4"/>`)
    parts.push(text(left + 6, at - 6, limit.name, { kind: 'soft' }))
  }
  for (const { x: at, name } of marks) {
    const place = number(across.place(at))
    parts.push(`<line x1="${place}" x2="${place}" y1="${top}" y2="${bottom}" class="base" stroke-dasharray="4 4"/>`)
    if (name) parts.push(text(Math.min(place + 5, WIDTH - wide(name) - 4), top + 10, name, { kind: 'soft' }))
  }
  const last = []
  series.forEach(({ name, points, color }, index) => {
    const kind = color ?? index + 1
    const placed = points.map(([at, value]) => [number(across.place(at)), number(up.place(value))])
    parts.push(`<polyline fill="none" class="line${kind}" stroke-width="2" stroke-linejoin="round" points="${placed.map((point) => point.join(',')).join(' ')}"/>`)
    if (dots) for (const [cx, cy] of placed) parts.push(`<circle cx="${cx}" cy="${cy}" r="4" class="fill${kind}"/>`)
    if (ends) last.push({ name, x: placed.at(-1)[0], y: placed.at(-1)[1] })
  })
  // The names at the lines' ends, fourteen pixels apart at least.
  last.sort((one, other) => one.y - other.y)
  for (let index = 1; index < last.length; index++) last[index].y = Math.max(last[index].y, last[index - 1].y + 14)
  for (const { name, x: end, y: at } of last) parts.push(text(end + 10, at + 4, name))
  return parts
}

export function lines({ title, about, x, y, series, limit, marks }) {
  const parts = [text(24, 30, title, { title: true })]
  if (about) parts.push(text(24, 50, about, { kind: 'soft' }))
  parts.push(...plot({ box: [64, 92, WIDTH - 110, 280], x, y, series, limit, marks }))
  return svg(336, title, about ?? title, parts)
}

/** Several plots of the same seconds, one under another, each with its own axis and its own series. */
export function timeline({ title, about, seconds, plots, marks = [] }) {
  const parts = [text(24, 30, title, { title: true })]
  if (about) parts.push(text(24, 50, about, { kind: 'soft' }))
  let top = 60
  plots.forEach(({ name, series, height = 110, domain }, index) => {
    if (series.length > 1) {
      parts.push(...legend(series.map((one) => one.name), top + 14))
      top += 18
    }
    const high = domain?.[1] ?? nice(Math.max(1, ...series.flatMap(({ points }) => points.map(([, value]) => value))))
    const bottom = top + 34 + height
    parts.push(
      ...plot({
        box: [64, top + 34, WIDTH - 32, bottom],
        x: { domain: [0, seconds], name: index === plots.length - 1 ? language.seconds : undefined },
        y: { domain: [0, high], name },
        series,
        marks: marks.map((mark) => (index === 0 ? mark : { x: mark.x })),
        ends: false,
        dots: false,
      }),
    )
    top = bottom + 24
  })
  return svg(top + 24, title, about ?? title, parts)
}

/** The least round figure over a value, for the end of an axis. */
export function nice(value) {
  const power = 10 ** Math.floor(Math.log10(value))
  return [1, 2, 2.5, 5, 10].map((factor) => factor * power).find((candidate) => candidate >= value)
}

/**
 * Columns in groups, one group for each name, one column for each series, over one axis; each column says its figure. A name
 * takes two lines where it has \n, and each of its lines fits in the room of its group.
 */
export function columns({ title, about, names, series, y }) {
  const parts = [text(24, 30, title, { title: true })]
  if (about) parts.push(text(24, 50, about, { kind: 'soft' }))
  if (series.length > 1) parts.push(...legend(series.map(({ name }) => name), 72))
  const [left, top, right, bottom] = [64, 108, WIDTH - 24, 290]
  const up = scale(y.domain, [bottom, top], y.log)
  for (const value of up.ticks) {
    const at = number(up.place(value))
    parts.push(`<line x1="${left}" x2="${right}" y1="${at}" y2="${at}" class="${value === up.ticks[0] ? 'base' : 'grid'}"/>`)
    parts.push(text(left - 8, at + 4, named(value), { anchor: 'end', kind: 'soft' }))
  }
  parts.push(text(left, top - 14, y.name, { kind: 'soft' }))
  const room = (right - left) / names.length
  const width = Math.min(44, (room - 24) / series.length - 2)
  names.forEach((name, group) => {
    const middle = left + room * (group + 0.5)
    name.split('\n').forEach((line, at) => {
      if (wide(line) > room - 8) throw new Error(`A chart's text does not fit under its column: "${line}"`)
      parts.push(text(middle, bottom + 18 + at * 15, line, { anchor: 'middle', kind: 'soft' }))
    })
    series.forEach(({ values }, index) => {
      const value = values[group]
      if (value === null || value === undefined) return
      const x = number(middle - ((width + 2) * series.length) / 2 + index * (width + 2) + 1)
      const at = number(Math.min(up.place(value), bottom - 1))
      const round = Math.min(4, bottom - at)
      parts.push(`<path class="fill${index + 1}" d="M${x} ${bottom}V${at + round}q0 ${-round} ${round} ${-round}h${width - 2 * round}q${round} 0 ${round} ${round}V${bottom}z"/>`)
      parts.push(text(x + width / 2, at - 5, named(value), { anchor: 'middle' }))
    })
  })
  const second = names.some((name) => name.includes('\n'))
  return svg(second ? 345 : 330, title, about ?? title, parts)
}

/** Rows, each with its name, its bar over one axis, and its figure; a thin line over the bar is its error. */
export function rows({ title, about, items, domain, log, unit }) {
  const parts = [text(24, 30, title, { title: true })]
  if (about) parts.push(text(24, 50, about, { kind: 'soft' }))
  const left = 24 + Math.max(...items.map(({ name }) => wide(name))) + 10
  const right = WIDTH - 24 - Math.max(...items.map(({ says }) => wide(says))) - 12
  const along = scale(domain, [left, right], log)
  const top = 70
  const bottom = top + items.length * 26
  for (const value of along.ticks) {
    const at = number(along.place(value))
    parts.push(`<line x1="${at}" x2="${at}" y1="${top}" y2="${bottom}" class="${value === along.ticks[0] ? 'base' : 'grid'}"/>`)
    parts.push(text(at, bottom + 18, named(value), { anchor: 'middle', kind: 'soft' }))
  }
  parts.push(text((left + right) / 2, bottom + 36, unit, { anchor: 'middle', kind: 'soft' }))
  items.forEach(({ name, value, error, says, color = 1 }, index) => {
    const y = top + index * 26 + 6
    const end = number(Math.max(along.place(value), left + 2))
    const round = Math.min(4, end - left)
    parts.push(text(left - 10, y + 11, name, { anchor: 'end' }))
    parts.push(`<path class="fill${color}" d="M${left} ${y}H${end - round}q${round} 0 ${round} ${round}v${14 - 2 * round}q0 ${round} ${-round} ${round}H${left}z"/>`)
    if (error) parts.push(`<line x1="${number(along.place(value - error))}" x2="${number(along.place(value + error))}" y1="${y + 7}" y2="${y + 7}" class="base" stroke-width="2"/>`)
    parts.push(text(right + 8, y + 11, says))
  })
  return svg(bottom + 52, title, about ?? title, parts)
}
