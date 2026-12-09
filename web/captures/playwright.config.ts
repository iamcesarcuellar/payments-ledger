import { join } from 'node:path'
import { defineConfig } from '@playwright/test'
import { LANGUAGE } from './run'

/** The language of the browser, for each language of the panel. */
const LOCALES: Record<string, string> = { en: 'en-US', es: 'es-CO' }

// The captures of the panel (make captures, ADR 276): Chromium in the pinned browser image, with no window and in a font of its own,
// against the stack under test's panel with its demo data.
export default defineConfig({
  testDir: '.',
  outputDir: '/tmp/captures-output',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 300_000,
  expect: { timeout: 20_000 },
  reporter: 'list',
  use: {
    browserName: 'chromium',
    launchOptions: { env: { ...process.env, FONTCONFIG_FILE: join(import.meta.dirname, 'fonts.conf') } },
    baseURL: process.env.LEDGER_PANEL_URL ?? 'http://web:8080',
    actionTimeout: 15_000,
    locale: LOCALES[LANGUAGE],
    timezoneId: 'America/Bogota',
  },
})
