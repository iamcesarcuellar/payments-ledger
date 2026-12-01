import { defineConfig, devices } from '@playwright/test'

// The panel in a browser (make test-web, ADR 146): Chromium in the pinned browser image, against the stack under test's
// panel, which forwards /api to its API. Everything a run leaves (reports, traces) goes into test-results, which the CI
// keeps for a few days when a run fails. No test retries: a test that fails sometimes is a defect.
export default defineConfig({
  testDir: 'e2e',
  outputDir: 'test-results/output',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 120_000,
  expect: { timeout: 20_000 },
  reporter: [['list'], ['json', { outputFile: 'test-results/report.json' }]],
  use: {
    baseURL: process.env.LEDGER_PANEL_URL ?? 'http://web:8080',
    // A click or a fill that finds nothing to act on fails in seconds, instead of waiting for the test's whole time.
    actionTimeout: 15_000,
    trace: 'retain-on-failure',
    locale: 'en-US',
    timezoneId: 'America/Bogota',
    viewport: { width: 1280, height: 900 },
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 900 } } }],
})
