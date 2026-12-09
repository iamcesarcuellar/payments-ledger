import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import { ENGLISH, LANGUAGE_KEY, LANGUAGES, type Language, localeOf, startingLanguage } from './languages'

export { LANGUAGES, type Language, languageOf, localeOf } from './languages'

// Every text a person reads comes from a translation key, in a file of texts per language (./languages). Each language's
// texts travel apart, and only the reader's is downloaded.
const TEXTS = import.meta.glob<Record<string, unknown>>('./locales/*.json', { import: 'default' })

/** Downloads a language's texts, once. */
async function download(language: Language): Promise<void> {
  if (i18n.hasResourceBundle(language, 'translation')) {
    return
  }
  const load = TEXTS[`./locales/${language}.json`]
  if (load === undefined) {
    throw new Error(`The panel has no texts in ${language}`)
  }
  i18n.addResourceBundle(language, 'translation', await load())
}

/**
 * Downloads a language's texts, and English's with them: the texts the backend writes in English are recognized by their
 * English shapes, and said in the reader's language (lib/system-texts.ts).
 */
export async function loadLanguage(language: Language): Promise<void> {
  await Promise.all([download(language), download(ENGLISH)])
}

/** The languages that have a file of texts: the panel offers each of them, and no other. */
export const TEXT_FILES = Object.keys(TEXTS).map((path) => path.replace('./locales/', '').replace('.json', ''))

function remembered(): string | null {
  try {
    return window.localStorage.getItem(LANGUAGE_KEY)
  } catch {
    return null
  }
}

/** Shows the panel in a language, and remembers it in this browser: it is the one the panel starts in from then on. */
export async function chooseLanguage(language: Language): Promise<void> {
  await loadLanguage(language)
  try {
    window.localStorage.setItem(LANGUAGE_KEY, language)
  } catch {
    // A browser that keeps nothing shows the language chosen until the page is left.
  }
  await i18n.changeLanguage(localeOf(language))
}

void i18n.use(initReactI18next).init({
  // The texts arrive with their language (loadLanguage): the panel is shown once the reader's are there.
  resources: {},
  partialBundledLanguages: true,
  lng: localeOf(ENGLISH),
  fallbackLng: ENGLISH,
  supportedLngs: LANGUAGES.map(({ code }) => code),
  nonExplicitSupportedLngs: true,
  load: 'languageOnly',
  interpolation: { escapeValue: false },
  initAsync: false,
})

// The page says its language, for screen readers, spelling and hyphenation.
i18n.on('languageChanged', (locale) => {
  if (typeof document !== 'undefined') {
    document.documentElement.lang = locale
  }
})

/** The panel's first language, chosen before anything is shown: its texts are downloaded first. */
export async function startPanelLanguage(): Promise<void> {
  const preferred = navigator.languages.length > 0 ? navigator.languages : [navigator.language]
  const language = startingLanguage(remembered(), preferred)
  await loadLanguage(language)
  await i18n.changeLanguage(localeOf(language))
}

export default i18n
