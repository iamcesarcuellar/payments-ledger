import { describe, expect, it } from 'vitest'
import { LANGUAGES, localeOf } from './languages'

/**
 * Every language says all that English says, and nothing else (ADR 282): the same keys, but for the forms of a count,
 * which are those its own rules of plural need; and in each text, the same places for values and the same tags of
 * components, which the panel fills. make lint checks the same of these files and of the captures' (deploy/docs/parity.mjs).
 */
const FILES = import.meta.glob<Record<string, unknown>>('./locales/*.json', { eager: true, import: 'default' })
const TEXTS = Object.fromEntries(
  Object.entries(FILES).map(([path, texts]) => [path.replace('./locales/', '').replace('.json', ''), flatten(texts)]),
)

const PLURAL = /_(zero|one|two|few|many|other)$/

function flatten(value: unknown, prefix = ''): Map<string, string> {
  if (typeof value === 'string') {
    return new Map([[prefix, value]])
  }
  return new Map(
    Object.entries(value as Record<string, unknown>).flatMap(([key, inner]) => [
      ...flatten(inner, prefix === '' ? key : `${prefix}.${key}`),
    ]),
  )
}

/** Each key without the form of a count it is, with the forms it has. */
function bases(texts: Map<string, string>): Map<string, Set<string>> {
  const found = new Map<string, Set<string>>()
  for (const key of texts.keys()) {
    const plural = PLURAL.exec(key)
    const base = plural === null ? key : key.slice(0, plural.index)
    const forms = found.get(base) ?? new Set<string>()
    if (plural?.[1] !== undefined) {
      forms.add(plural[1])
    }
    found.set(base, forms)
  }
  return found
}

/** The places for values of a text, and the tags of its components. */
function placesOf(text: string): string {
  const places = [...text.matchAll(/\{\{\s*([\w.-]+)[^}]*\}\}/g)].map((match) => match[1] ?? '')
  const tags = [...text.matchAll(/<\/?\d+>/g)].map((match) => match[0])
  return [...new Set([...places, ...tags])].sort().join(' ')
}

const ENGLISH = TEXTS.en ?? new Map<string, string>()
const OTHERS = LANGUAGES.map(({ code }) => code).filter((code) => code !== 'en')

describe('the languages of the panel', () => {
  it('have each a file of texts, and no file is of another language', () => {
    expect(Object.keys(TEXTS).sort()).toEqual(LANGUAGES.map(({ code }) => code).sort())
  })

  it.each(OTHERS)('%s has the keys of English, and no other', (language) => {
    const english = bases(ENGLISH)
    const other = bases(TEXTS[language] ?? new Map<string, string>())
    expect(
      [...other.keys()].filter((base) => !english.has(base)),
      'keys English has not',
    ).toEqual([])
    expect(
      [...english.keys()].filter((base) => !other.has(base)),
      'keys it lacks',
    ).toEqual([])
  })

  it.each(OTHERS)('%s has the forms of a count its rules need, where English counts', (language) => {
    const english = bases(ENGLISH)
    const needed = new Intl.PluralRules(localeOf(language)).resolvedOptions().pluralCategories as string[]
    const wrong: string[] = []
    for (const [base, forms] of bases(TEXTS[language] ?? new Map<string, string>())) {
      const englishForms = english.get(base)
      if (englishForms === undefined) {
        continue
      }
      const wanted = englishForms.size === 0 ? [] : needed.filter((form) => form !== 'zero' || englishForms.has('zero'))
      if ([...forms].sort().join(' ') !== [...wanted].sort().join(' ')) {
        wrong.push(
          `${base}: ${[...forms].sort().join(' ') || '(none)'}, and it needs ${wanted.sort().join(' ') || '(none)'}`,
        )
      }
    }
    expect(wrong).toEqual([])
  })

  it.each(OTHERS)('%s has the places and tags of English in each text', (language) => {
    const texts = TEXTS[language] ?? new Map<string, string>()
    const englishForms = bases(ENGLISH)
    const wrong: string[] = []
    for (const [key, text] of texts) {
      const plural = PLURAL.exec(key)
      const base = plural === null ? key : key.slice(0, plural.index)
      const form = plural?.[1]
      const englishKey =
        form === undefined ? key : `${base}_${englishForms.get(base)?.has(form) === true ? form : 'other'}`
      const english = ENGLISH.get(englishKey)
      if (english === undefined) {
        continue
      }
      const [said, englishSaid] = [placesOf(text), placesOf(english)]
      // A form for one may say "one" where the others say {{count}}: what it says beyond the count is the same.
      const less = (places: string) =>
        places
          .split(' ')
          .filter((place) => place !== 'count')
          .join(' ')
      if (said !== englishSaid && !(form === 'one' && less(said) === less(englishSaid))) {
        wrong.push(`${key}: ${said || '(none)'}, and in English ${englishSaid || '(none)'}`)
      }
    }
    expect(wrong).toEqual([])
  })
})
