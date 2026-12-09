import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createInstance, type TOptions } from 'i18next'

/** What a run is asked for, by deploy/captures/captures.sh. */
export const LANGUAGE = process.env.LEDGER_CAPTURE_LANGUAGE ?? 'en'
export const THEMES = (process.env.LEDGER_CAPTURE_THEMES ?? 'light,dark').split(',').map((theme) => {
  if (theme !== 'light' && theme !== 'dark') {
    throw new Error(`There is no theme “${theme}”: only light and dark`)
  }
  return theme
})

/** Where the captures go. */
export const FOLDER = join(given('LEDGER_CAPTURES'), LANGUAGE)

function given(variable: string): string {
  const value = process.env[variable]
  if (value === undefined) {
    throw new Error(`${variable} is not there`)
  }
  return value
}

/** What is written on a film, at its foot: a title, and a line under it. */
export interface Title {
  title: string
  line: string
}

/** What is written with the captures, in one language: no words of theirs are in the code. */
interface Texts {
  /** What every film says of what it shows, from beginning to end. */
  notice: string
  /** For each film, by its scene, what is written on each part of it. */
  films: Record<string, Record<string, Title>>
  /** The pages of the films that have words alone. */
  cards: Record<string, Title & { notes: string[] }>
  /** For each capture that a document shows, by its scene: the line it goes with, and what is read in its place. */
  documents: Record<string, { caption: string; alt: string }>
  /**
   * What the script looks for among the demo data, as the demo writes it in the run's language (ADR 284): the marketplace, a
   * payer of its payments, and the payer of the payment that a film sends.
   */
  demo: { marketplace: string; payer: string; newPayer: string }
}

function read(path: string): unknown {
  return JSON.parse(readFileSync(join(import.meta.dirname, path), 'utf8'))
}

export const TEXTS = read(`texts/${LANGUAGE}.json`) as Texts

const panel = createInstance()
void panel.init({
  lng: LANGUAGE,
  resources: { [LANGUAGE]: { translation: read(`../src/i18n/locales/${LANGUAGE}.json`) as Record<string, string> } },
  interpolation: { escapeValue: false },
})

/** What the panel says, in the run's language: the script finds a button as a person does, by its words. */
export function says(key: string, options: TOptions = {}): string {
  const words = panel.t(key, options)
  if (words === key) {
    throw new Error(`The panel has no text “${key}” in ${LANGUAGE}`)
  }
  return words
}
