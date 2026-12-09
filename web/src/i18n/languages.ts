/**
 * The panel's languages (ADR 283), with nothing of the browser nor of the build in them: the panel, its tests in a
 * browser and the captures read them alike. Each has a file of texts, src/i18n/locales/<code>.json. The locale is the
 * region its dates, numbers and money are written for, and the language the page says it is in: the Spanish is that of
 * Colombia. The name is the language's own, as it is offered.
 */
export const LANGUAGES = [
  { code: 'en', locale: 'en', name: 'English' },
  { code: 'es', locale: 'es-CO', name: 'Español' },
] as const

export type Language = (typeof LANGUAGES)[number]['code']

/** Where the panel keeps the reader's choice, in their browser. */
export const LANGUAGE_KEY = 'payments-ledger.language'

export const ENGLISH: Language = 'en'

export const isLanguage = (value: unknown): value is Language => LANGUAGES.some(({ code }) => code === value)

/** The language of a locale, such as es for es-CO; undefined for one the panel has not. */
export function languageOf(locale: string): Language | undefined {
  const code = locale.toLowerCase().split('-')[0]
  return isLanguage(code) ? code : undefined
}

/** The locale of a language: what the dates, numbers and money are written with. */
export function localeOf(language: Language): string {
  return LANGUAGES.find(({ code }) => code === language)?.locale ?? ENGLISH
}

/**
 * The language to start in: the one the reader chose in this browser, or else, the first time, the first of the
 * browser's languages that the panel has (any Spanish is the panel's Spanish), or else English.
 */
export function startingLanguage(chosen: string | null, preferred: readonly string[]): Language {
  if (isLanguage(chosen)) {
    return chosen
  }
  for (const locale of preferred) {
    const language = languageOf(locale)
    if (language !== undefined) {
      return language
    }
  }
  return ENGLISH
}
