import i18n, { type TFunction } from 'i18next'

/**
 * What the backend writes in English and the panel shows (ADR 283): the description of an entry or a hold that an operation
 * made, a settlement file's reason for being refused, a batch's last failure. The API keeps answering in English: those texts
 * are values of its contract. The panel says each in its reader's language by its shape. The English texts (systemTexts in
 * en.json) are the shapes, written as the backend writes them, with a place for each value; each language says the same with
 * the same places. A value is said in the reader's language too when it has a shape of its own. A text of no known shape,
 * such as one a person wrote, is shown as it arrived.
 */
interface Shape {
  key: string
  pattern: RegExp
  places: string[]
  /** How much of the shape is its own words: the longest shapes are tried first, the most particular before the general. */
  words: number
}

const PLACE = /\{\{\s*(\w+)\s*\}\}/g

let known: { from: Record<string, unknown>; shapes: Shape[] } | undefined

/** The shapes of the backend's texts, from English's texts: the panel downloads them with any other language's. */
function shapes(): Shape[] {
  const english = i18n.getResourceBundle('en', 'translation') as Record<string, unknown> | undefined
  const texts = (english?.systemTexts ?? {}) as Record<string, unknown>
  if (known?.from === texts) {
    return known.shapes
  }
  const made = Object.entries(texts)
    .filter((entry): entry is [string, string] => typeof entry[1] === 'string')
    .map(([key, text]) => {
      const places = [...text.matchAll(PLACE)].map((match) => match[1] ?? '')
      const literal = text.split(PLACE).filter((_, index) => index % 2 === 0)
      const source = literal.map((part) => part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('(.*?)')
      return { key, pattern: new RegExp(`^${source}$`, 's'), places, words: literal.join('').length }
    })
    .sort((one, other) => other.words - one.words || one.key.localeCompare(other.key))
  known = { from: texts, shapes: made }
  return made
}

/** A text of the backend in the reader's language, or as it arrived when it has no known shape. */
export function systemText(t: TFunction, text: string | null | undefined): string {
  if (text === null || text === undefined || text === '') {
    return text ?? ''
  }
  for (const { key, pattern, places } of shapes()) {
    const match = pattern.exec(text)
    if (match !== null) {
      const values = Object.fromEntries(places.map((place, index) => [place, systemText(t, match[index + 1] ?? '')]))
      return t(`systemTexts.${key}`, values)
    }
  }
  return text
}
