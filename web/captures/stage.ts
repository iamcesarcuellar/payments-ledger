import { expect, type Locator, type Page } from '@playwright/test'
import { type Language, localeOf } from '../src/i18n/languages'
import { LANGUAGE, says, TEXTS } from './run'

/** The day and the hour that the panel shows as now: a Wednesday, at ten in the morning. The months count from zero. */
const NOW = { year: 2026, month: 11, day: 2, hour: 10 }

/** One of the payments of the demo data, as the demo writes it in the run's language. */
const PAYER = TEXTS.demo.payer

/**
 * Runs in the page, before the panel does. Nothing moves by itself, and no caret blinks. And the dates that the panel writes are
 * the same in every run: today is always the same day, the others keep their distance from it, and every hour is the same hour.
 * The rail's days are the exception: the demo closes three of them in a few minutes, so its days run ahead of the clock. Each keeps
 * its distance from the rail's open day, which is today: a settlement file is never received before the day it settles.
 * Only how a date is written changes, not what the panel asks for or does.
 */
function sameInEveryRun({ now, railToday }: { now: typeof NOW; railToday: string }): void {
  const still = new CSSStyleSheet()
  still.replaceSync(
    '*, ::before, ::after, ::backdrop { animation: none !important; transition: none !important; caret-color: transparent !important }',
  )
  document.adoptedStyleSheets = [...document.adoptedStyleSheets, still]

  const dayOf = (date: Date) => Math.floor((date.getTime() - date.getTimezoneOffset() * 60_000) / 86_400_000)
  // A day of the rail is written as its noon in UTC (railDay, src/lib/reconciliation.ts); an instant of the API never falls on it.
  const railDay = (date: Date) => date.getTime() % 86_400_000 === 43_200_000
  const today = (date: Date) => (railDay(date) ? dayOf(new Date(`${railToday}T12:00:00Z`)) : dayOf(new Date()))
  const written = Object.getOwnPropertyDescriptor(Intl.DateTimeFormat.prototype, 'format')
  Object.defineProperty(Intl.DateTimeFormat.prototype, 'format', {
    ...written,
    get(this: Intl.DateTimeFormat) {
      const write = written?.get?.call(this) as (date: Date) => string
      return this.resolvedOptions().dateStyle === undefined
        ? write
        : (date: Date) => write(new Date(now.year, now.month, now.day + dayOf(date) - today(date), now.hour))
    },
  })
}

/**
 * Runs in the page. What the product makes anew in every run is written the same in all of them: the identifiers, which become the
 * first one that the page shows, the second one, and so on (two that are the same stay the same, and two that are not, do not),
 * also where the panel cuts them, which is where their title has them whole; and the day inside a reference. And an entry's seal is
 * not shown: whether it has one yet, and which, depends on the minute in which the page is looked at.
 */
function sameIdentifiers(notSealed: string): void {
  const page = window as unknown as { identifiers?: Map<string, string> }
  const given = (page.identifiers ??= new Map<string, string>())
  const sameAs = (identifier: string) => {
    const mine = given.get(identifier) ?? `019ade3a-5c00-7d41-8b26-${String(given.size + 1).padStart(12, '0')}`
    given.set(identifier, mine)
    given.set(mine, mine)
    return mine
  }
  const texts = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
  for (let node = texts.nextNode(); node !== null; node = texts.nextNode()) {
    const text = node.nodeValue ?? ''
    const whole = node.parentElement?.closest('[title]')?.getAttribute('title') ?? text
    const same = text
      .replace(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/g, sameAs)
      .replace(/^[0-9a-f]{8}…[0-9a-f]{4}$/, () => sameAs(whole).replace(/^(.{8}).*(.{4})$/, '$1…$2'))
      .replace(/SIMPHANTOM\d{8}/g, 'SIMPHANTOM20261203')
    if (same !== text) {
      node.nodeValue = same
    }
    if (node.parentElement !== null && (text === notSealed || node.parentElement.matches('a[href^="/seals/"]'))) {
      node.parentElement.style.visibility = 'hidden'
    }
  }
}

/** Makes a page ready to be captured, before it opens anything. */
export async function prepare(page: Page): Promise<void> {
  await page.emulateMedia({ reducedMotion: 'reduce', colorScheme: 'light' })
  // The rail's open day, from the simulator's own API: the day its next close settles.
  const settlement = await page.request.get('/simulator/api/v1/settlement')
  expect(settlement.ok()).toBe(true)
  const { settlementDate } = (await settlement.json()) as { settlementDate: string }
  await page.addInitScript(sameInEveryRun, { now: NOW, railToday: settlementDate })
}

/** The page as it has to be in the instant in which it is captured: with all it has to show, and the same as in any run. */
export async function steady(page: Page): Promise<void> {
  await expect(page.getByText(says('states.loading'), { exact: true })).toHaveCount(0)
  await page.evaluate(sameIdentifiers, says('trail.notSealed'))
}

/** Fills the form to sign in, as whoever tries the product for the first time does, and gives its button. */
export async function fillSignIn(page: Page): Promise<Locator> {
  await page.goto('/login')
  await page.locator('#email').fill('demo@example.com')
  await page.locator('#password').fill('password')
  return page.getByRole('button', { name: says('auth.login.submit'), exact: true })
}

/** Waits for the panel: of the demo's marketplace, in the run's language, and written in the captures' font. */
export async function signedIn(page: Page): Promise<void> {
  await expect(page.getByRole('button', { name: new RegExp(`^${TEXTS.demo.marketplace}`) })).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', localeOf(LANGUAGE as Language))
  const browser = await page.context().newCDPSession(page)
  await browser.send('DOM.enable')
  await browser.send('CSS.enable')
  const { root } = await browser.send('DOM.getDocument')
  const { nodeId } = await browser.send('DOM.querySelector', { nodeId: root.nodeId, selector: 'h1' })
  const { fonts } = await browser.send('CSS.getPlatformFontsForNode', { nodeId })
  expect(fonts.map((font) => font.familyName)).toEqual(['Liberation Sans'])
  await browser.detach()
}

/** Signs in, as a person does. */
export async function signIn(page: Page): Promise<void> {
  await (await fillSignIn(page)).click()
  await signedIn(page)
}

/** The link of a screen in the menu. */
export function inMenu(page: Page, screen: string): Locator {
  return page.locator('aside').getByRole('link', { name: says(`nav.${screen}`), exact: true })
}

/** Goes to a screen by the menu. */
export async function go(page: Page, screen: string): Promise<void> {
  await inMenu(page, screen).click()
  await expect(page.getByRole('heading', { level: 1, name: says(`${screen}.title`), exact: true })).toBeVisible()
}

/** A card of the screen, by its heading. */
export function card(page: Page, heading: string): Locator {
  return page
    .locator('main .rounded-lg')
    .filter({ has: page.getByRole('heading', { level: 2, name: heading, exact: true }) })
}

/** A payment in the list of payments, by who paid it: the last one, which comes first. */
export function paymentFrom(page: Page, payer = PAYER): Locator {
  return page.getByRole('row').getByRole('link', { name: payer, exact: true }).first()
}

/** Waits for the screen of a payment, with what it was charged. */
export async function paymentOpened(page: Page, payer = PAYER): Promise<void> {
  await expect(
    page.getByRole('heading', { level: 1, name: says('payment.title', { payer }), exact: true }),
  ).toBeVisible()
  await expect(card(page, says('charges.title')).getByRole('row', { name: says('charges.net') })).toBeVisible()
}

/** Opens a payment of the demo data, from the list of payments. */
export async function openPayment(page: Page): Promise<void> {
  await go(page, 'payments')
  await paymentFrom(page).click()
  await paymentOpened(page)
}

/** Waits, in the system's health, until no event waits and no consumer is behind. */
export async function caughtUp(page: Page): Promise<void> {
  const outbox = card(page, says('health.outbox.title'))
  await expect(outbox.getByText(says('health.nothingWaits'), { exact: true })).toBeVisible()
  const consumers = card(page, says('health.consumers.title'))
  for (const consumer of ['movements-projection', 'webhooks', 'reconciliation-movements']) {
    const row = consumers.getByRole('row').filter({ hasText: says(`health.consumers.names.${consumer}`) })
    await expect(row.getByRole('cell', { name: '0', exact: true })).toHaveCount(3)
  }
  const system = page.locator('section[aria-labelledby="health-system"]')
  await expect(system.getByText(says('health.states.attention'), { exact: true })).toHaveCount(0)
  await expect(system.getByText(says('health.states.bad'), { exact: true })).toHaveCount(0)
}

/** A difference in the list of those found, by its type. */
export function differenceOf(page: Page, type: string): Locator {
  return page.getByRole('row').getByRole('link', { name: says(`reconciliation.differenceTypes.${type}`), exact: true })
}

/** Opens a difference, from the list of those found, and gives its heading. */
export async function openDifference(page: Page, type: string): Promise<Locator> {
  await differenceOf(page, type).click()
  const name = says(`reconciliation.differenceTypes.${type}`)
  const heading = page.getByRole('heading', { level: 1, name, exact: true })
  await expect(heading).toBeVisible()
  return heading
}
