import { randomInt } from 'node:crypto'
import { appendFileSync, mkdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { expect, type APIRequestContext, type Browser, type BrowserContext, type Page } from '@playwright/test'
import { LANGUAGE_KEY } from '../src/i18n/languages'

/** What the panel says in a language, by the key of its text: a check finds what a reader of that language sees. */
export type Say = (key: string, values?: Record<string, string>) => string

/** The panel's texts in a language, from its file of texts, with their places filled as the panel fills them. */
export function textsOf(language: string): Say {
  const texts: unknown = JSON.parse(
    readFileSync(join(import.meta.dirname, `../src/i18n/locales/${language}.json`), 'utf8'),
  )
  return (key, values = {}) => {
    const text = key
      .split('.')
      .reduce<unknown>(
        (at, part) => (typeof at === 'object' && at !== null ? (at as Record<string, unknown>)[part] : undefined),
        texts,
      )
    if (typeof text !== 'string') {
      throw new Error(`The panel has no text ${key} in ${language}`)
    }
    return text.replace(/\{\{\s*(\w+)\s*\}\}/g, (place, name: string) => values[name] ?? place)
  }
}

/** The beginning of a text, up to its first place for a value: what a name that carries a value starts with. */
export function startOf(text: string): RegExp {
  return new RegExp(`^${(text.split('{{')[0] ?? '').replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`)
}

/** Shows the panel in a language from the next page it opens on, as a reader who chose it does. */
export async function speak(page: Page, language: string): Promise<void> {
  await page.evaluate(([key, value]) => window.localStorage.setItem(key, value), [LANGUAGE_KEY, language] as const)
}

/** Shows every page of a browser's context in a language from its first, as to a reader who chose it before. */
export async function speakFromTheStart(context: BrowserContext, language: string): Promise<void> {
  await context.addInitScript(([key, value]) => window.localStorage.setItem(key, value), [
    LANGUAGE_KEY,
    language,
  ] as const)
}

/**
 * Notes the secrets a test used, its session's cookies and a token's secret shown once, for the check of the stack's
 * logs that follows the run (ADR 179): one value per line, in the folder the run names; nothing when it names none.
 */
export function noteSecrets(...values: (string | null | undefined)[]): void {
  const folder = process.env.LEDGER_NOTED_SECRETS ?? ''
  const noted = values.filter((value): value is string => typeof value === 'string' && value.trim() !== '')
  if (folder === '' || noted.length === 0) {
    return
  }
  mkdirSync(folder, { recursive: true })
  // Browsers that run at once, each in its own container, may have processes of the same number: the run tells them apart.
  const run = process.env.LEDGER_BROWSER_RUN ?? ''
  appendFileSync(
    join(folder, `browser-${run === '' ? '' : `${run}-`}${String(process.pid)}.txt`),
    noted.map((value) => `${value.trim()}\n`).join(''),
  )
}

/** Notes the cookies of the page's session, as the browser keeps them and as the panel sends the CSRF one back. */
async function noteCookies(page: Page): Promise<void> {
  const cookies = await page.context().cookies()
  noteSecrets(...cookies.flatMap((cookie) => [cookie.value, decodeURIComponent(cookie.value)]))
}

/** The demo's people: one per role, all with the demo's password (make demo, docs/testing.md). */
export const PEOPLE = {
  owner: 'demo@example.com',
  admin: 'admin@example.com',
  operator: 'operator@example.com',
  viewer: 'viewer@example.com',
} as const

export type Person = keyof typeof PEOPLE

const PASSWORD = 'password'
const ACTIVE_ORGANIZATION = 'payments-ledger.active-organization'

/** Signs in through the form, as a person does, and waits for the panel. */
export async function signIn(page: Page, person: Person, organization = 'Demo Marketplace SAS'): Promise<void> {
  await page.goto('/login')
  await page.locator('#email').fill(PEOPLE[person])
  await page.locator('#password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeAttached()
  await useOrganization(page, organization)
  await noteCookies(page)
}

/** A new page of its own, signed in as that person: another person, or the same one in another tab. */
export async function personPage(
  browser: Browser,
  person: Person,
  organization = 'Demo Marketplace SAS',
): Promise<Page> {
  const page = await (await browser.newContext()).newPage()
  await signIn(page, person, organization)
  return page
}

/** Makes an organization the active one, as the switcher does, and reloads the panel in it. */
export async function useOrganization(page: Page, name: string): Promise<string> {
  const id = await organizationId(page.request, name)
  await page.evaluate(
    ([key, value]) => {
      localStorage.setItem(key, value)
    },
    [ACTIVE_ORGANIZATION, id] as const,
  )
  await page.reload()
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeAttached()
  return id
}

/** The identifier of one of the signed-in person's organizations, by its name. */
export async function organizationId(request: APIRequestContext, name: string): Promise<string> {
  const answer = await request.get('/api/v1/organizations')
  expect(answer.status()).toBe(200)
  const body = (await answer.json()) as { items: { id: string; name: string }[] }
  const found = body.items.find((item) => item.name === name)
  if (found === undefined) {
    throw new Error(`The organization ${name} is not one of the signed-in person's`)
  }
  return found.id
}

/** Opens a page of the panel by its address and waits for its heading. */
export async function open(page: Page, path: string, heading: string | RegExp): Promise<void> {
  await page.goto(path)
  await expect(page.getByRole('heading', { level: 1, name: heading })).toBeVisible()
}

/**
 * A value that no other run of the tests uses: what a test types is told apart from everything else. Drawn from a strong
 * random source, as every identifier the tests make up is.
 */
export function unique(prefix: string): string {
  return `${prefix}-${Date.now().toString(36)}-${randomInt(1_000_000).toString(36)}`
}

// What this run of the tests drew, so that it never draws a value twice (ADR 151). The tests that draw run in one
// browser, one process; the mechanical check, which runs beside it, draws nothing.
const drawn = new Set<string>()

function fresh(draw: () => string): string {
  for (;;) {
    const value = draw()
    if (!drawn.has(value)) {
      drawn.add(value)
      return value
    }
  }
}

/** An account number of ten digits that the simulated bank pays (it ends in none of 0001, 0004, 0006 or 0090). */
export function accountNumber(): string {
  return fresh(() => `40${String(randomInt(100_000)).padStart(5, '0')}201`)
}

/**
 * A mobile number for a key, drawn at random between 3992000000 and 3994999999: the prefix 399 of the examples, in a block
 * that no fixed example of the demo uses.
 */
export function mobileNumber(): string {
  return fresh(() => `399${2_000_000 + randomInt(3_000_000)}`)
}

/** A citizen's identity number of ten digits, drawn at random between 9992000000 and 9999999999, as the examples are. */
export function documentNumber(): string {
  return fresh(() => `999${2_000_000 + randomInt(8_000_000)}`)
}

/**
 * A write of the API with the page's session, as the panel sends it (its CSRF token from the cookie, the active
 * organization in its header): for what a test prepares, not for what it tests.
 */
export async function write(
  page: Page,
  path: string,
  body: unknown,
  organization: string,
  key?: string,
): Promise<Record<string, unknown>> {
  const cookies = await page.context().cookies()
  let csrf = cookies.find((cookie) => cookie.name === 'XSRF-TOKEN')?.value
  if (csrf === undefined) {
    await page.request.get('/api/v1/auth/csrf')
    csrf = (await page.context().cookies()).find((cookie) => cookie.name === 'XSRF-TOKEN')?.value ?? ''
  }
  await noteCookies(page)
  const headers: Record<string, string> = {
    'X-XSRF-TOKEN': decodeURIComponent(csrf),
    'Organization-Id': organization,
    'Content-Type': 'application/json',
  }
  if (key !== undefined) {
    headers['Idempotency-Key'] = key
  }
  const answer = await page.request.post(`/api/v1${path}`, { headers, data: body })
  expect(answer.ok(), `POST ${path}: ${answer.status()} ${await answer.text()}`).toBe(true)
  return (await answer.json()) as Record<string, unknown>
}

/** A manual hold of a new funded wallet of the organization, active; answers its identifier. */
export async function activeHold(page: Page, organization: string): Promise<string> {
  const reference = unique('HOLD')
  const wallet = await write(
    page,
    '/wallets',
    { holder: { kind: 'customer', externalReference: reference, name: `Synthetic ${reference}` }, currency: 'COP' },
    organization,
  )
  const account = (wallet.account as { id: string }).id
  const accounts = await page.request.get('/api/v1/accounts', { headers: { 'Organization-Id': organization } })
  const capital = (
    (await accounts.json()) as { items: { id: string; purpose: string | null; currency: string }[] }
  ).items.find((item) => item.purpose === 'payout_bank' && item.currency === 'COP')
  await write(
    page,
    '/entries',
    {
      description: 'Synthetic funding',
      lines: [
        { accountId: capital?.id, side: 'debit', amount: 100_000, currency: 'COP' },
        { accountId: account, side: 'credit', amount: 100_000, currency: 'COP' },
      ],
    },
    organization,
    unique('fund'),
  )
  const hold = await write(
    page,
    '/holds',
    {
      accountId: account,
      amount: 10_000,
      currency: 'COP',
      description: `Synthetic hold ${reference}`,
      expiresIn: 3_600,
    },
    organization,
    unique('hold'),
  )
  return hold.id as string
}

/**
 * A custom posting account of the organization, active, in COP, under its expenses group (5000): the starter chart's
 * own accounts are not edited by hand. Answers its code.
 */
export async function customAccount(page: Page, organization: string): Promise<string> {
  const accounts = await page.request.get('/api/v1/accounts', { headers: { 'Organization-Id': organization } })
  const group = ((await accounts.json()) as { items: { id: string; code: string }[] }).items.find(
    (item) => item.code === '5000',
  )
  const code = `5000.C${unique('')
    .replace(/[^A-Za-z0-9]/g, '')
    .slice(-10)
    .toUpperCase()}`
  await write(
    page,
    '/accounts',
    { parentId: group?.id, code, name: 'Synthetic costs', kind: 'posting', currency: 'COP' },
    organization,
    unique('account'),
  )
  return code
}

/** An open invitation of the organization, to a synthetic address nobody registered with. Answers its identifier. */
export async function openInvitation(page: Page, organization: string): Promise<string> {
  const invitation = await write(
    page,
    '/organization/invitations',
    { email: `${unique('invited')}@example.test`, role: 'viewer' },
    organization,
    unique('invitation'),
  )
  return invitation.id as string
}

/** Answers the shared confirmation dialog with its confirming button. */
export async function confirm(page: Page, title: string | RegExp, button = 'Confirm'): Promise<void> {
  const dialog = page.getByRole('alertdialog', { name: title })
  await expect(dialog).toBeVisible()
  await dialog.getByRole('button', { name: button, exact: true }).click()
  await expect(dialog).toBeHidden()
}
