import { readdirSync } from 'node:fs'
import { join } from 'node:path'
import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Locator, type Page, type Response } from '@playwright/test'
import {
  activeHold,
  customAccount,
  openInvitation,
  organizationId,
  type Say,
  signIn,
  speak,
  speakFromTheStart,
  startOf,
  textsOf,
} from './helpers'
import { DIALOGS, ROUTES, WIDTHS } from './surfaces'

/**
 * The mechanical check of the interface (ADR 147): every route, every dialog of the shared confirmation and the four
 * states of the screens that read (loading, empty, error, no permission), at each width of surfaces.ts and in each
 * language the panel has, measured in the DOM: nothing comes out of its box nor out of the window, except what scrolls on
 * purpose (EXCEPTIONS says each and why). Each route and dialog also passes the automatic accessibility check with no
 * finding of serious or critical impact, and shows no code of the API as it came: only through a translatable text.
 * It reads in Demo Marketplace SAS, the organization of the demo data with the most of everything. In each language, the
 * check looks for what it clicks and waits for by the words of that language's texts, as its reader would.
 */
const ORGANIZATION = 'Demo Marketplace SAS'

/**
 * The languages the panel has: one file of texts each. The check walks every one of them, or those that
 * LEDGER_LAYOUT_LANGUAGES names, when make test-web runs each language in a browser of its own, at once (ADR 285).
 */
const NAMED = (process.env.LEDGER_LAYOUT_LANGUAGES ?? '').split(' ').filter((language) => language !== '')
const LANGUAGES = readdirSync(join(import.meta.dirname, '../src/i18n/locales'))
  .map((file) => file.replace('.json', ''))
  .filter((language) => NAMED.length === 0 || NAMED.includes(language))

/**
 * What may be wider than its box on purpose, each with its reason: the browser lets a person scroll it, or hides what
 * does not fit and the full value is one hover or one step away.
 */
const EXCEPTIONS: { selector: string; reason: string }[] = [
  {
    selector: '[role="region"][tabindex="0"]',
    reason: 'A table scrolls sideways inside its own region, which takes the focus.',
  },
  { selector: '.overflow-x-auto', reason: 'A box made to scroll sideways.' },
  { selector: '.overflow-auto', reason: 'A box made to scroll both ways (a payload, a list).' },
  {
    selector: '.truncate',
    reason: 'A value cut with an ellipsis on purpose; its whole text is in its title or one step away.',
  },
  { selector: '.sr-only', reason: 'Text only for screen readers, clipped to nothing by design.' },
  { selector: 'pre', reason: 'A payload shown as it is, in a box that scrolls.' },
]

/** The fields of the API's answers whose values are codes: each must be shown through its text, never as it is. */
const CODE_FIELDS = new Set([
  'status',
  'kind',
  'type',
  'reason',
  'role',
  'side',
  'purpose',
  'closedHow',
  'cause',
  'outcome',
  'entryKind',
  'concept',
  'direction',
  'disabledReason',
  'cancelReason',
  'creditedTo',
  'holderKind',
  'normalSide',
  'rejectionReason',
  'balanceConstraint',
  'origin',
])

interface Finding {
  where: string
  what: string
}

/** A finding of the accessibility check, with the first elements it is about. */
function axeFinding(violation: {
  id: string
  impact?: string | null
  help: string
  nodes: { target: unknown[] }[]
}): string {
  const nodes = violation.nodes
    .slice(0, 5)
    .map((node) => node.target.map(String).join(' '))
    .join('; ')
  return `${violation.id} (${violation.impact ?? ''}): ${violation.help}, ${String(violation.nodes.length)} elements: ${nodes}`
}

/** Measures the page as it is now: what comes out of its box or out of the window, outside the exceptions. */
async function overflows(page: Page, where: string): Promise<Finding[]> {
  const found = await page.evaluate(
    (exceptions: string[]) => {
      const excepted = (element: Element) => exceptions.some((selector) => element.closest(selector) !== null)
      const describe = (element: Element) => {
        const id = element.id === '' ? '' : `#${element.id}`
        const classes =
          typeof element.className === 'string' && element.className !== ''
            ? `.${element.className.trim().split(/\s+/).slice(0, 3).join('.')}`
            : ''
        const text = (element.textContent ?? '').trim().replace(/\s+/g, ' ').slice(0, 60)
        return `${element.tagName.toLowerCase()}${id}${classes} “${text}”`
      }
      const results: string[] = []
      const viewport = document.documentElement.clientWidth
      if (document.documentElement.scrollWidth > viewport + 1) {
        // What makes the page wide: the elements that go out of the window while their parent does not, excepted or not.
        const escaping = Array.from(document.querySelectorAll('body *')).filter((element) => {
          const box = element.getBoundingClientRect()
          const parent = element.parentElement?.getBoundingClientRect()
          return box.width > 0 && box.right > viewport + 1 && (parent === undefined || parent.right <= viewport + 1)
        })
        results.push(
          `the page is ${String(document.documentElement.scrollWidth)} px wide in a window of ${String(viewport)} px,` +
            ` because of ${escaping.slice(0, 3).map(describe).join('; ') || 'nothing that goes out of the window'}`,
        )
      }
      for (const element of Array.from(document.querySelectorAll('body *'))) {
        if (excepted(element) || !(element instanceof HTMLElement || element instanceof SVGElement)) {
          continue
        }
        const box = element.getBoundingClientRect()
        if (box.width === 0 || box.height === 0) {
          continue
        }
        if (box.right > viewport + 1 || box.left < -1) {
          results.push(
            `${describe(element)} goes out of the window (${String(Math.round(box.left))} to ${String(Math.round(box.right))} px)`,
          )
          continue
        }
        if (element instanceof HTMLElement) {
          const style = getComputedStyle(element)
          const visible = style.overflowX === 'visible'
          if (visible && element.scrollWidth > element.clientWidth + 1 && element.clientWidth > 0) {
            results.push(
              `${describe(element)} holds ${String(element.scrollWidth)} px in a box of ${String(element.clientWidth)} px`,
            )
          }
        }
      }
      return results
    },
    EXCEPTIONS.map((exception) => exception.selector),
  )
  return found.map((what) => ({ where, what }))
}

/** Whether a dialog is in the middle of the window, as far from its left side as from its right, and from its top as from its foot. */
async function outOfTheMiddle(dialog: Locator, where: string): Promise<Finding[]> {
  const { left, right, above, below } = await dialog.evaluate((element) => {
    const box = element.getBoundingClientRect()
    const { clientWidth, clientHeight } = document.documentElement
    return { left: box.left, right: clientWidth - box.right, above: box.top, below: clientHeight - box.bottom }
  })
  if (Math.abs(left - right) <= 2 && Math.abs(above - below) <= 2) {
    return []
  }
  const sides = [left, right, above, below].map((side) => String(Math.round(side))).join(', ')
  return [{ where, what: `the dialog is out of the middle: left, right, above and below it there are ${sides} px` }]
}

/** The codes of the API's answers that the page shows as they came, outside payloads shown on purpose. */
async function rawCodes(page: Page, codes: Set<string>, where: string): Promise<Finding[]> {
  const shown = await page.evaluate(
    (values: string[]) => {
      const raw = new Set(values)
      const found: string[] = []
      const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
      for (let node = walker.nextNode(); node !== null; node = walker.nextNode()) {
        const text = (node.textContent ?? '').trim()
        const parent = node.parentElement
        if (text === '' || parent === null || parent.closest('pre, code, [data-raw]') !== null) {
          continue
        }
        if (raw.has(text) && parent.closest('[aria-hidden="true"], .sr-only') === null) {
          found.push(text)
        }
      }
      return [...new Set(found)]
    },
    [...codes],
  )
  return shown.map((code) => ({ where, what: `shows the API's code “${code}” as it came` }))
}

/** Collects the code values of every JSON answer of the API, from the moment it is called. */
/**
 * What the browser refused because of the panel's content security policy (ADR 163), as its console says it: a style or
 * a script written inline, or anything from another origin. The policy has no exception for inline code, so the panel
 * must never need one.
 */
function collectRefusals(page: Page): string[] {
  const refusals: string[] = []
  page.on('console', (message) => {
    if (message.type() === 'error' && message.text().includes('Content Security Policy')) {
      refusals.push(`${page.url()}: ${message.text().split('\n')[0] ?? ''}`)
    }
  })
  return refusals
}

function collectCodes(page: Page): Set<string> {
  const codes = new Set<string>()
  const visit = (value: unknown, field?: string) => {
    if (Array.isArray(value)) {
      value.forEach((item) => visit(item, field))
    } else if (value !== null && typeof value === 'object') {
      for (const [name, inner] of Object.entries(value)) {
        visit(inner, name)
      }
    } else if (
      typeof value === 'string' &&
      field !== undefined &&
      CODE_FIELDS.has(field) &&
      /^[a-z]+(_[a-z]+)+$|^[a-z]+(-[a-z]+)+$/.test(value)
    ) {
      codes.add(value)
    }
  }
  page.on('response', (response: Response) => {
    if (response.url().includes('/api/v1/') && (response.headers()['content-type'] ?? '').includes('json')) {
      response
        .json()
        .then((body: unknown) => visit(body))
        .catch(() => undefined)
    }
  })
  return codes
}

/** Waits until the page has settled: its heading or main region in place, and nothing left loading. */
async function settled(page: Page, say: Say): Promise<void> {
  await expect(page.locator('main, [role="alertdialog"], form').first()).toBeVisible()
  await expect(page.getByText(say('states.loading'), { exact: true })).toHaveCount(0, { timeout: 30_000 })
}

/** The first identifier a list of the API answers, for a route that needs one. */
async function first(
  page: Page,
  organization: string,
  path: string,
  pick = (item: Record<string, unknown>) => item.id,
): Promise<string> {
  const answer = await page.request.get(`/api/v1${path}`, { headers: { 'Organization-Id': organization } })
  expect(answer.status(), path).toBe(200)
  const body = (await answer.json()) as { items: Record<string, unknown>[] }
  const item = body.items.find((candidate) => pick(candidate) !== undefined && pick(candidate) !== null)
  if (item === undefined) {
    throw new Error(`The demo data has nothing at ${path} for the check`)
  }
  return String(pick(item))
}

/** Every route of the router as an address the check opens, with the demo data's identifiers. */
async function addresses(page: Page, organization: string): Promise<Record<(typeof ROUTES)[number], string>> {
  // The merchant of the demo with keys, a payout destination, money and both pricing exceptions, so that every dialog of
  // a wallet's page opens on it.
  const wallet = await first(page, organization, '/wallets?limit=50', (item) =>
    (item.holder as { name: string }).name === 'Café Demo Manila' ? item.id : undefined,
  )
  const account = await first(page, organization, '/accounts', (item) =>
    item.kind === 'posting' ? item.id : undefined,
  )
  const difference = await first(page, organization, '/reconciliation/differences?limit=50&status=open')
  const adjusted = await first(
    page,
    organization,
    '/entries?limit=200&kind=reconciliation_adjustment',
    (item) => (item.origin as { id: string } | null)?.id,
  )
  const seal = await first(page, organization, '/seals?limit=5', (item) => item.number)
  return {
    '/login': '/login',
    '/register': '/register',
    '/': '/',
    accounts: '/accounts',
    'accounts/:accountId': `/accounts/${account}`,
    wallets: '/wallets',
    'wallets/:walletId': `/wallets/${wallet}`,
    'reports/withholding-summary': `/reports/withholding-summary?walletId=${wallet}&year=${String(new Date().getFullYear())}`,
    entries: '/entries',
    'entries/new': '/entries/new',
    'entries/:entryId': `/entries/${await first(page, organization, '/entries?limit=5')}`,
    holds: '/holds',
    'holds/:holdId': `/holds/${await first(page, organization, '/holds?limit=5')}`,
    payments: '/payments',
    'payments/:paymentId': `/payments/${await first(page, organization, '/payments?limit=5')}`,
    payouts: '/payouts',
    'payouts/batches': '/payouts/batches',
    'payouts/batches/:batchId': `/payouts/batches/${await first(page, organization, '/payouts/batches?limit=5')}`,
    'payouts/:payoutId': `/payouts/${await first(page, organization, '/payouts?limit=5')}`,
    pricing: '/pricing',
    reconciliation: '/reconciliation',
    'reconciliation/settlement-files/:fileId': `/reconciliation/settlement-files/${await first(
      page,
      organization,
      '/reconciliation/settlement-files?limit=5',
    )}`,
    'reconciliation/differences/:differenceId': `/reconciliation/differences/${difference}`,
    'reconciliation/adjustments/:adjustmentId': `/reconciliation/adjustments/${adjusted}`,
    reports: '/reports',
    health: '/health',
    seals: '/seals',
    'seals/:number': `/seals/${seal}`,
    tokens: '/tokens',
    security: '/security',
    webhooks: '/webhooks',
    'webhooks/:webhookId': `/webhooks/${await first(page, organization, '/webhooks')}`,
    simulator: '/simulator',
    organization: '/organization',
    password: '/password',
    'organizations/new': '/organizations/new',
    '*': '/a-page-the-panel-does-not-have',
  }
}

/** How the check opens each dialog: the address where its trigger is, and the steps up to the dialog. */
const OPENERS: Record<
  (typeof DIALOGS)[number],
  {
    at: (routes: Record<string, string>) => string
    open: (page: Page, routes: Record<string, string>, say: Say) => Promise<void>
  }
> = {
  // The menu of an account the check made for itself: only custom accounts are edited by hand, and the demo has none.
  'accounts.closeConfirm': {
    at: () => '/accounts',
    open: async (page, routes, say) => {
      await page
        .getByRole('row')
        .filter({ hasText: routes.customAccount ?? '' })
        .getByRole('button', { name: startOf(say('accounts.actionsFor')) })
        .click()
      await page.getByRole('menuitem', { name: say('accounts.close'), exact: true }).click()
    },
  },
  'wallet.closeConfirm': {
    at: (routes) => routes['wallets/:walletId'] ?? '',
    open: (page, _, say) => page.getByRole('button', { name: say('wallet.close') }).click(),
  },
  'entry.reverseTitle': {
    at: () => '/entries?kind=manual',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('entries.title') })
        .getByRole('link')
        .first()
        .click()
      await page.getByRole('button', { name: say('entry.reverse'), exact: true }).click()
    },
  },
  // A manual hold the check placed for itself: the demo's active holds come from operations, released only by them.
  'hold.releaseConfirm': {
    at: (routes) => routes.manualHold ?? '',
    open: async (page, _, say) => {
      await page.getByRole('button', { name: say('hold.release'), exact: true }).click()
    },
  },
  'payment.returnConfirm': {
    at: () => '/payments?status=completed',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('payments.title') })
        .getByRole('link')
        .first()
        .click()
      await page.getByRole('button', { name: say('payment.return'), exact: true }).click()
      await page.getByRole('button', { name: say('payment.returnSubmit') }).click()
    },
  },
  'refunds.confirm': {
    at: () => '/payments?status=completed',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('payments.title') })
        .getByRole('link')
        .first()
        .click()
      await page.getByRole('button', { name: say('payment.refund'), exact: true }).click()
      await page.locator('#refundAmount').fill('10')
      await page
        .getByRole('button', { name: say('refunds.submit'), exact: true })
        .last()
        .click()
    },
  },
  'payout.cancelConfirm': {
    at: () => '/payouts?status=requested',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('payouts.title') })
        .getByRole('link')
        .first()
        .click()
      await page.getByRole('button', { name: say('payout.cancel') }).click()
    },
  },
  'payouts.closeNow.confirm': {
    at: () => '/payouts',
    open: (page, _, say) => page.getByRole('button', { name: say('payouts.closeNow.action') }).click(),
  },
  'pricing.fee.removeConfirm': {
    at: () => '/pricing',
    open: (page, _, say) => page.getByRole('button', { name: say('pricing.fee.remove') }).click(),
  },
  'merchantPricing.fee.removeConfirm': {
    at: (routes) => routes['wallets/:walletId'] ?? '',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('merchantPricing.fee.title'), exact: true })
        .getByRole('button', { name: say('merchantPricing.fee.remove') })
        .click()
    },
  },
  'merchantPricing.release.removeConfirm': {
    at: (routes) => routes['wallets/:walletId'] ?? '',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('merchantPricing.release.title'), exact: true })
        .getByRole('button', { name: say('merchantPricing.release.remove') })
        .click()
    },
  },
  'walletKeys.cancelConfirm': {
    at: (routes) => routes['wallets/:walletId'] ?? '',
    open: (page, _, say) =>
      page
        .getByRole('button', { name: say('walletKeys.cancel'), exact: true })
        .first()
        .click(),
  },
  'destinations.deactivateConfirm': {
    at: (routes) => routes['wallets/:walletId'] ?? '',
    open: (page, _, say) =>
      page
        .getByRole('button', { name: say('destinations.deactivate') })
        .first()
        .click(),
  },
  'requestPayout.confirm': {
    at: (routes) => routes['wallets/:walletId'] ?? '',
    open: async (page, _, say) => {
      await page.locator('#payoutAmount').fill('1000')
      await page.getByRole('button', { name: say('requestPayout.submit') }).click()
    },
  },
  'webhook.disableConfirm': {
    at: (routes) => routes['webhooks/:webhookId'] ?? '',
    open: (page, _, say) => page.getByRole('button', { name: say('webhook.disable') }).click(),
  },
  'webhook.rotateConfirm': {
    at: (routes) => routes['webhooks/:webhookId'] ?? '',
    open: (page, _, say) => page.getByRole('button', { name: say('webhook.rotate') }).click(),
  },
  'organization.removeConfirm': {
    at: () => '/organization',
    open: (page, _, say) =>
      page
        .getByRole('button', { name: say('organization.remove'), exact: true })
        .last()
        .click(),
  },
  'organization.cancelInvitationConfirm': {
    at: () => '/organization',
    open: (page, _, say) =>
      page
        .getByRole('region', { name: say('organization.invitations') })
        .getByRole('button', { name: say('organization.cancelInvitation') })
        .first()
        .click(),
  },
  'reconciliation.actions.approveConfirm': {
    at: () => '/reconciliation?status=open&type=duplicate',
    open: async (page, _, say) => {
      await page
        .getByRole('region', { name: say('reconciliation.differences.title') })
        .getByRole('link')
        .first()
        .click()
      await page.getByRole('button', { name: say('reconciliation.actions.approve') }).click()
    },
  },
  'simulator.send.confirm': {
    at: () => '/simulator',
    open: async (page, _, say) => {
      await page.locator('#simKeyType').selectOption('mobile')
      await page.locator('#simKeyValue').fill('3995550201')
      await page.getByRole('button', { name: say('simulator.send.check') }).click()
      await page.locator('#simAmount').fill('1000')
      await page.getByRole('button', { name: say('simulator.send.submit') }).click()
    },
  },
  'simulator.bank.day.confirm': {
    at: () => '/simulator',
    open: (page, _, say) => page.getByRole('button', { name: say('simulator.bank.day.close') }).click(),
  },
  'simulator.settlement.day.confirm': {
    at: () => '/simulator',
    open: (page, _, say) =>
      page.getByRole('button', { name: say('simulator.settlement.day.close'), exact: true }).click(),
  },
}

/**
 * A read of the page itself: every GET of the API and of the simulator, except the session's (/me), which the panel's
 * frame needs on every page. The states are forced on these.
 */
function pageRead(url: URL): boolean {
  return (
    (url.pathname.startsWith('/api/v1/') && url.pathname !== '/api/v1/me') || url.pathname.startsWith('/simulator/api/')
  )
}

type State = 'loading' | 'empty' | 'error' | 'forbidden'

/** What a state answers to the page's reads; loading never answers. */
const ANSWERS: Record<Exclude<State, 'loading'>, { status: number; contentType: string; body: string }> = {
  empty: { status: 200, contentType: 'application/json', body: JSON.stringify({ items: [], nextCursor: null }) },
  error: {
    status: 404,
    contentType: 'application/problem+json',
    body: JSON.stringify({ type: 'about:blank#synthetic-not-found', title: 'Not found', status: 404 }),
  },
  forbidden: {
    status: 403,
    contentType: 'application/problem+json',
    body: JSON.stringify({
      type: 'https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#permission-denied',
      title: 'Permission denied',
      status: 403,
      permission: 'payments.view',
    }),
  },
}

/** How each state shows: the shared components of web/src/components/ui/states.tsx. */
const SHOWN: Record<State, (page: Page, say: Say) => ReturnType<Page['getByText']>> = {
  loading: (page, say) => page.getByText(say('states.loading'), { exact: true }).first(),
  empty: (page) => page.getByRole('status').first(),
  error: (page) => page.getByRole('alert').first(),
  forbidden: (page, say) => page.getByText(say('states.forbiddenTitle')).first(),
}

/**
 * The lists, by route, and the path of the API whose answer is the list: empty is forced on that read alone, the
 * screen's other reads answered as they are. A screen of one thing has no empty state; it is loading, an error or a
 * permission it lacks.
 */
const LISTS: Record<string, string> = {
  accounts: '/api/v1/accounts',
  wallets: '/api/v1/wallets',
  entries: '/api/v1/entries',
  holds: '/api/v1/holds',
  payments: '/api/v1/payments',
  payouts: '/api/v1/payouts',
  'payouts/batches': '/api/v1/payouts/batches',
  seals: '/api/v1/seals',
  tokens: '/api/v1/organization/tokens',
  security: '/api/v1/organization/security-events',
  webhooks: '/api/v1/webhooks',
}

/** The routes that read nothing of their own, with why: no state of theirs can be forced. */
const READ_NOTHING: Record<string, string> = {
  '/login': 'The sign-in form reads only the settings of sign-in, shows no state of that read and works without it.',
  '/register':
    'The registration form reads only the settings of sign-in, shows no state of that read and works without it.',
  'organizations/new': 'The form of a new organization reads nothing until it is sent.',
  password:
    'The form of a new password reads only the settings of sign-in, shows no state of that read and works without it.',
  '*': 'The page that is not found reads nothing.',
}

for (const language of LANGUAGES) {
  const say = textsOf(language)

  test(`every route, at every width, in ${language}: nothing out of its box, no serious finding, no raw code`, async ({
    page,
  }) => {
    test.setTimeout(30 * 60_000)
    await signIn(page, 'owner', ORGANIZATION)
    await speak(page, language)
    const organization = await organizationId(page.request, ORGANIZATION)
    const routes = await addresses(page, organization)
    const codes = collectCodes(page)
    const refusals = collectRefusals(page)
    const findings: Finding[] = []
    const accessibility: Finding[] = []
    // Each screen is opened once, at the first width, and measured at every width by resizing the window: the panel
    // reads no width in its code (a unit test sees to it, src/surfaces.test.ts), so a screen resized to a width lays out
    // as one opened at it.
    for (const route of ROUTES) {
      if (route === '/login' || route === '/register') {
        continue
      }
      await page.setViewportSize({ width: WIDTHS[0], height: 900 })
      await page.goto(routes[route])
      for (const width of WIDTHS) {
        const where = `${route} at ${String(width)} px`
        await page.setViewportSize({ width, height: 900 })
        await settled(page, say)
        findings.push(...(await overflows(page, where)))
        findings.push(...(await rawCodes(page, codes, where)))
        if (width === WIDTHS[0]) {
          const result = await new AxeBuilder({ page }).analyze()
          for (const violation of result.violations.filter(
            (item) => item.impact === 'serious' || item.impact === 'critical',
          )) {
            accessibility.push({ where, what: axeFinding(violation) })
          }
        }
      }
    }
    const signedOut = await page.context().browser()?.newContext()
    if (signedOut !== undefined) {
      await speakFromTheStart(signedOut, language)
    }
    const fresh = await signedOut?.newPage()
    if (fresh !== undefined) {
      for (const route of ['/login', '/register']) {
        await fresh.setViewportSize({ width: WIDTHS[0], height: 900 })
        await fresh.goto(route)
        for (const width of WIDTHS) {
          await fresh.setViewportSize({ width, height: 900 })
          await settled(fresh, say)
          findings.push(...(await overflows(fresh, `${route} at ${String(width)} px`)))
          if (width === WIDTHS[0]) {
            const result = await new AxeBuilder({ page: fresh }).analyze()
            for (const violation of result.violations.filter(
              (item) => item.impact === 'serious' || item.impact === 'critical',
            )) {
              accessibility.push({ where: route, what: axeFinding(violation) })
            }
          }
        }
      }
    }
    await signedOut?.close()
    // Every list is reported whole, each with its own name: the run says everything it found at once.
    expect.soft(findings, 'what comes out of its box or shows a code as it came').toEqual([])
    expect.soft(accessibility, 'serious or critical findings of the accessibility check').toEqual([])
    expect.soft(refusals, 'what the content security policy refused').toEqual([])
  })

  test(`every dialog, at every width, in ${language}: nothing out of its box and no serious finding`, async ({
    page,
  }) => {
    test.setTimeout(30 * 60_000)
    await signIn(page, 'owner', ORGANIZATION)
    await speak(page, language)
    const organization = await organizationId(page.request, ORGANIZATION)
    // A manual hold of its own and an open invitation, made through the API before the browser's writes are refused
    // below.
    await openInvitation(page, organization)
    const routes: Record<string, string> = {
      ...(await addresses(page, organization)),
      manualHold: `/holds/${await activeHold(page, organization)}`,
      customAccount: await customAccount(page, organization),
    }
    // No write leaves the browser: every dialog is answered "Cancel", and a write that slipped through is refused here.
    await page.route('**/api/v1/**', (route) => (route.request().method() === 'GET' ? route.continue() : route.abort()))
    await page.route('**/simulator/api/**', (route) =>
      route.request().method() === 'GET' ? route.continue() : route.abort(),
    )
    const findings: Finding[] = []
    const accessibility: Finding[] = []
    const unopened: string[] = []
    const refusals = collectRefusals(page)
    // Each dialog is opened once, at the first width, and measured at every width by resizing the window, as the routes
    // are: the dialog is the page's own, placed by its style alone.
    for (const key of DIALOGS) {
      const opener = OPENERS[key]
      const dialog = page.getByRole('alertdialog')
      await page.setViewportSize({ width: WIDTHS[0], height: 900 })
      try {
        await page.goto(opener.at(routes))
        await settled(page, say)
        await opener.open(page, routes, say)
        await expect(dialog).toBeVisible({ timeout: 10_000 })
      } catch (failure) {
        // A dialog that does not open is a finding of its own; the check goes on with the next one.
        unopened.push(`${key}: ${(failure instanceof Error ? failure.message : String(failure)).split('\n')[0] ?? ''}`)
        continue
      }
      for (const width of WIDTHS) {
        const where = `${key} at ${String(width)} px`
        await page.setViewportSize({ width, height: 900 })
        await settled(page, say)
        findings.push(...(await overflows(page, where)), ...(await outOfTheMiddle(dialog, where)))
        if (width === WIDTHS[0]) {
          const result = await new AxeBuilder({ page }).include('[role="alertdialog"]').analyze()
          for (const violation of result.violations.filter(
            (item) => item.impact === 'serious' || item.impact === 'critical',
          )) {
            accessibility.push({ where, what: axeFinding(violation) })
          }
        }
      }
      await dialog.getByRole('button', { name: say('confirm.cancel'), exact: true }).click()
      await expect(dialog).toBeHidden()
    }
    expect.soft(unopened, 'dialogs the check could not open').toEqual([])
    expect.soft(findings, 'what comes out of its box in a dialog, or a dialog out of the middle').toEqual([])
    expect.soft(accessibility, 'serious or critical findings of the accessibility check in a dialog').toEqual([])
    expect.soft(refusals, 'what the content security policy refused in a dialog').toEqual([])
  })

  // One test for every width: each screen is opened once in each state, at the first width, and measured at every width
  // by resizing the window, as the routes are. A page takes more memory with every screen it opens, and only lets go of it
  // when its test ends: opened once for all the widths, a language's screens fit in the container's memory.
  test(`the four states of every screen that reads, at every width, in ${language}`, async ({ page }) => {
    test.setTimeout(20 * 60_000)
    await signIn(page, 'owner', ORGANIZATION)
    await speak(page, language)
    const organization = await organizationId(page.request, ORGANIZATION)
    const routes = await addresses(page, organization)
    const findings: Finding[] = []
    const unreached: string[] = []
    for (const route of ROUTES) {
      if (route in READ_NOTHING) {
        continue
      }
      const list = LISTS[route]
      const states: State[] =
        list === undefined ? ['loading', 'error', 'forbidden'] : ['loading', 'empty', 'error', 'forbidden']
      for (const state of states) {
        let reads = 0
        await page.route(pageRead, async (request) => {
          const forced = state !== 'empty' || new URL(request.request().url()).pathname === list
          if (request.request().method() !== 'GET' || !forced) {
            await request.continue()
            return
          }
          reads++
          if (state !== 'loading') {
            await request.fulfill(ANSWERS[state])
          }
        })
        await page.setViewportSize({ width: WIDTHS[0], height: 900 })
        await page.goto(routes[route])
        const shown = SHOWN[state](page, say)
        for (const width of WIDTHS) {
          const where = `${route} ${state} at ${String(width)} px`
          await page.setViewportSize({ width, height: 900 })
          try {
            await expect(shown).toBeVisible({ timeout: 10_000 })
          } catch {
            unreached.push(`${where}: its ${state} state did not show (${String(reads)} reads forced)`)
          }
          findings.push(...(await overflows(page, where)))
        }
        await page.unrouteAll({ behavior: 'ignoreErrors' })
      }
    }
    expect.soft(unreached, 'states that did not show').toEqual([])
    expect.soft(findings, 'what comes out of its box in a state').toEqual([])
  })
}
