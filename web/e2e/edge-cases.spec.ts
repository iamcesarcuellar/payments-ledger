import { expect, test, type Page, type Request } from '@playwright/test'
import { activeHold, confirm, open, organizationId, signIn, unique, write } from './helpers'

/**
 * The interface's edge cases, one test per case (ADR 146): double clicks and double submits, a slow and a fast network,
 * a lost answer and the client's retry, answers that arrive out of order, two tabs at once, a session that ends in the
 * middle of an action, told apart from a permission the role lacks, and where a screen starts when the person moves
 * between screens or filters one. Each test works in Demo Wallet SAS, with data of its own.
 */
const ORGANIZATION = 'Demo Wallet SAS'

/** The writes the page sends to the API, as they leave the browser. */
function writesOf(page: Page): Request[] {
  const writes: Request[] = []
  page.on('request', (request) => {
    if (request.url().includes('/api/v1/') && request.method() !== 'GET') {
      writes.push(request)
    }
  })
  return writes
}

/** Opens the form of a new wallet and fills it; answers the reference it typed. */
async function fillNewWallet(page: Page): Promise<string> {
  await open(page, '/wallets', 'Wallets')
  await page.getByRole('button', { name: 'New wallet' }).click()
  const reference = unique('EDGE')
  await page.locator('#newWalletKind').selectOption('customer')
  await page.locator('#newWalletCurrency').selectOption('COP')
  await page.locator('#newWalletName').fill(`Synthetic holder ${reference}`)
  await page.locator('#newWalletReference').fill(reference)
  return reference
}

/** How many wallets the organization has whose holder has this reference. */
async function walletsWith(page: Page, reference: string): Promise<number> {
  const answer = await page.request.get(`/api/v1/wallets?q=${encodeURIComponent(reference)}&limit=50`, {
    headers: { 'Organization-Id': await organizationId(page.request, ORGANIZATION) },
  })
  const body = (await answer.json()) as { items: { holder: { externalReference: string } }[] }
  return body.items.filter((item) => item.holder.externalReference === reference).length
}

test.describe('double click and double submit', () => {
  test('a double click on a write sends it once, and makes one wallet', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const reference = await fillNewWallet(page)
    const writes = writesOf(page)
    await page.getByRole('button', { name: 'Create wallet' }).dblclick()
    await expect(page.getByRole('heading', { level: 1, name: `Synthetic holder ${reference}` })).toBeVisible()
    expect(writes.filter((request) => request.url().endsWith('/api/v1/wallets'))).toHaveLength(1)
    expect(await walletsWith(page, reference)).toBe(1)
  })

  test('a form submitted twice at once, by two clicks in the same instant, sends one request', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const reference = await fillNewWallet(page)
    const writes = writesOf(page)
    await page.getByRole('button', { name: 'Create wallet' }).evaluate((button: HTMLButtonElement) => {
      button.click()
      button.click()
    })
    await expect(page.getByRole('heading', { level: 1, name: `Synthetic holder ${reference}` })).toBeVisible()
    expect(writes.filter((request) => request.url().endsWith('/api/v1/wallets'))).toHaveLength(1)
    expect(await walletsWith(page, reference)).toBe(1)
  })

  test('a transition asked for twice at once, a hold released, sends one request and shows no error', async ({
    page,
  }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const organization = await organizationId(page.request, ORGANIZATION)
    const hold = await activeHold(page, organization)
    await open(page, `/holds/${hold}`, /Synthetic hold/)
    const writes = writesOf(page)
    await page.getByRole('button', { name: 'Release', exact: true }).click()
    const dialog = page.getByRole('alertdialog')
    await dialog.getByRole('button', { name: 'Confirm' }).evaluate((button: HTMLButtonElement) => {
      button.click()
      button.click()
    })
    await expect(page.getByText('Released').first()).toBeVisible()
    expect(writes.filter((request) => request.url().endsWith('/release'))).toHaveLength(1)
    await expect(page.getByRole('alert')).toHaveCount(0)
  })
})

test.describe('slow and fast network', () => {
  test('while a slow answer is on its way the button cannot be pressed again and says it is waiting', async ({
    page,
  }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const reference = await fillNewWallet(page)
    let release: () => void = () => undefined
    const held = new Promise<void>((resolve) => {
      release = resolve
    })
    await page.route('**/api/v1/wallets', async (route) => {
      if (route.request().method() === 'POST') {
        await held
      }
      await route.continue()
    })
    const writes = writesOf(page)
    const button = page.getByRole('button', { name: /Create wallet|Creating…/ })
    await button.click()
    await expect(button).toBeDisabled()
    await expect(button).toHaveText('Creating…')
    await button.click({ force: true })
    release()
    await expect(page.getByRole('heading', { level: 1, name: `Synthetic holder ${reference}` })).toBeVisible()
    expect(writes.filter((request) => request.url().endsWith('/api/v1/wallets'))).toHaveLength(1)
  })

  test('a fast answer leaves the next screen whole, with nothing still waiting', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const reference = await fillNewWallet(page)
    await page.getByRole('button', { name: 'Create wallet' }).click()
    await expect(page.getByRole('heading', { level: 1, name: `Synthetic holder ${reference}` })).toBeVisible()
    await expect(page.getByText('Creating…')).toHaveCount(0)
    await expect(page.getByText('Loading…')).toHaveCount(0)
    await expect(page.getByText(reference).first()).toBeVisible()
  })
})

test.describe('a lost answer and the client’s retry', () => {
  test('a wallet whose answer was lost is asked for again with the same key, and made once', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const reference = await fillNewWallet(page)
    const keys: string[] = []
    let lost = false
    await page.route('**/api/v1/wallets', async (route) => {
      if (route.request().method() !== 'POST') {
        await route.continue()
        return
      }
      keys.push(route.request().headers()['idempotency-key'] ?? '')
      if (!lost) {
        lost = true
        await route.fetch()
        await route.abort('failed')
        return
      }
      await route.continue()
    })
    await page.getByRole('button', { name: 'Create wallet' }).click()
    await expect(page.getByText('The server could not be reached. Check your connection and try again.')).toBeVisible()
    await page.getByRole('button', { name: 'Create wallet' }).click()
    await expect(page.getByRole('heading', { level: 1, name: `Synthetic holder ${reference}` })).toBeVisible()
    expect(keys).toHaveLength(2)
    expect(keys[1]).toBe(keys[0])
    expect(await walletsWith(page, reference)).toBe(1)
  })

  test('a token whose answer was lost is asked for again with the same key, and made once', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    await open(page, '/tokens', 'Tokens')
    await page.getByRole('button', { name: 'New token' }).click()
    const name = unique('edge-token')
    await page.locator('#tokenName').fill(name)
    await page.locator('[id="scope-payments.view"]').check()
    const bodies: string[] = []
    let lost = false
    await page.route('**/api/v1/organization/tokens', async (route) => {
      if (route.request().method() !== 'POST') {
        await route.continue()
        return
      }
      bodies.push(`${route.request().headers()['idempotency-key'] ?? ''} ${route.request().postData() ?? ''}`)
      if (!lost) {
        lost = true
        await route.fetch()
        await route.abort('failed')
        return
      }
      await route.continue()
    })
    await page.getByRole('button', { name: 'Create token' }).click()
    await expect(page.getByText('The server could not be reached. Check your connection and try again.')).toBeVisible()
    await page.getByRole('button', { name: 'Create token' }).click()
    // The API made the token with the first ask and answers the second without its secret, which it never keeps: the
    // screen says so, and what to do.
    await expect(
      page.getByText(`Token “${name}” was created, but the answer that carried its secret was lost`),
    ).toBeVisible()
    expect(bodies).toHaveLength(2)
    expect(bodies[1]).toBe(bodies[0])
    await page.reload()
    await expect(page.getByRole('row').filter({ hasText: name })).toHaveCount(1)
  })
})

test.describe('answers out of order', () => {
  test('the answer of an older search never replaces the answer of the newer one', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const organization = await organizationId(page.request, ORGANIZATION)
    const prefix = unique('ORDER')
    for (const suffix of ['A', 'B']) {
      await write(
        page,
        '/wallets',
        {
          holder: { kind: 'customer', externalReference: `${prefix}-${suffix}`, name: `Synthetic ${prefix}-${suffix}` },
          currency: 'COP',
        },
        organization,
      )
    }
    await open(page, '/wallets', 'Wallets')
    let releaseOld: () => void = () => undefined
    const oldHeld = new Promise<void>((resolve) => {
      releaseOld = resolve
    })
    await page.route('**/api/v1/wallets?*', async (route) => {
      const query = new URL(route.request().url()).searchParams.get('q') ?? ''
      if (query === `${prefix}-A`) {
        await oldHeld
      }
      await route.continue()
    })
    const search = page.locator('#walletSearch')
    await search.fill(`${prefix}-A`)
    await page.waitForRequest((request) => request.url().includes(`q=${prefix}-A`))
    await search.fill(`${prefix}-B`)
    const region = page.getByRole('region', { name: 'Wallets' })
    await expect(region.getByText(`Synthetic ${prefix}-B`)).toBeVisible()
    const oldAnswer = page.waitForResponse((response) => response.url().includes(`q=${prefix}-A`))
    releaseOld()
    await oldAnswer
    await expect(region.getByText(`Synthetic ${prefix}-B`)).toBeVisible()
    await expect(region.getByText(`Synthetic ${prefix}-A`)).toHaveCount(0)
  })
})

test.describe('two tabs at once', () => {
  test('the same release asked for in two tabs has one effect, and both tabs end showing it released', async ({
    page,
  }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const organization = await organizationId(page.request, ORGANIZATION)
    const hold = await activeHold(page, organization)
    const other = await page.context().newPage()
    await open(page, `/holds/${hold}`, /Synthetic hold/)
    await open(other, `/holds/${hold}`, /Synthetic hold/)
    // The second tab asks first and waits on its confirmation while the first releases; then it confirms.
    await other.getByRole('button', { name: 'Release', exact: true }).click()
    await expect(other.getByRole('alertdialog', { name: /^Release the hold/ })).toBeVisible()
    await page.getByRole('button', { name: 'Release', exact: true }).click()
    await confirm(page, /^Release the hold/)
    await expect(page.getByRole('button', { name: 'Release', exact: true })).toHaveCount(0)
    // Releasing a released hold answers it as it is (the transition is idempotent): no error, the real state.
    await confirm(other, /^Release the hold/)
    await expect(other.getByRole('button', { name: 'Release', exact: true })).toHaveCount(0)
    await expect(other.getByRole('alert')).toHaveCount(0)
    const state = await page.request.get(`/api/v1/holds/${hold}`, { headers: { 'Organization-Id': organization } })
    expect(((await state.json()) as { status: string }).status).toBe('released')
  })

  test('a tab looked at again shows what another tab changed meanwhile', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const organization = await organizationId(page.request, ORGANIZATION)
    const hold = await activeHold(page, organization)
    const other = await page.context().newPage()
    await open(page, `/holds/${hold}`, /Synthetic hold/)
    await open(other, `/holds/${hold}`, /Synthetic hold/)
    await hidden(other)
    await page.getByRole('button', { name: 'Release', exact: true }).click()
    await confirm(page, /^Release the hold/)
    await expect(page.getByRole('button', { name: 'Release', exact: true })).toHaveCount(0)
    await expect(other.getByRole('button', { name: 'Release', exact: true })).toHaveCount(1)
    await visible(other)
    await expect(other.getByRole('button', { name: 'Release', exact: true })).toHaveCount(0)
  })

  test('a session signed out and in again in one tab leaves the other able to write, with what was typed', async ({
    page,
  }) => {
    await signIn(page, 'owner', ORGANIZATION)
    const reference = await fillNewWallet(page)
    const other = await page.context().newPage()
    await signIn(other, 'owner', ORGANIZATION)
    await other.getByRole('button', { name: 'Account menu' }).click()
    await other.getByRole('menuitem', { name: 'Sign out' }).click()
    await expect(other.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible()
    await signIn(other, 'owner', ORGANIZATION)
    await page.getByRole('button', { name: 'Create wallet' }).click()
    await expect(page.getByRole('heading', { level: 1, name: `Synthetic holder ${reference}` })).toBeVisible()
    expect(await walletsWith(page, reference)).toBe(1)
  })
})

test.describe('a session that ends, and a permission the role lacks', () => {
  test('a session that ended in the middle of an action sends the person to sign in, and back where they were', async ({
    page,
  }) => {
    await signIn(page, 'owner', ORGANIZATION)
    await fillNewWallet(page)
    const other = await page.context().newPage()
    await other.goto('/')
    await other.getByRole('button', { name: 'Account menu' }).click()
    await other.getByRole('menuitem', { name: 'Sign out' }).click()
    await page.getByRole('button', { name: 'Create wallet' }).click()
    await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible()
    await expect(page.getByText('Your session ended. Sign in again to go back where you were.')).toBeVisible()
    await page.locator('#email').fill('demo@example.com')
    await page.locator('#password').fill('password')
    await page.getByRole('button', { name: 'Sign in' }).click()
    await expect(page.getByRole('heading', { level: 1, name: 'Wallets' })).toBeVisible()
  })

  test('a permission the role lacks is said on its screen, and is not taken for an ended session', async ({ page }) => {
    await signIn(page, 'owner', ORGANIZATION)
    await fillNewWallet(page)
    await page.route('**/api/v1/wallets', async (route) => {
      if (route.request().method() !== 'POST') {
        await route.continue()
        return
      }
      await route.fulfill({
        status: 403,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          type: 'https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#permission-denied',
          title: 'Permission denied',
          status: 403,
          detail: 'The role does not allow it.',
          permission: 'wallets.manage',
        }),
      })
    })
    await page.getByRole('button', { name: 'Create wallet' }).click()
    await expect(page.getByText('Your role in this organization does not allow that.')).toBeVisible()
    await expect(page.getByRole('heading', { level: 1, name: 'Wallets' })).toBeVisible()
    await expect(page.locator('#newWalletReference')).not.toHaveValue('')
    expect(new URL(page.url()).pathname).toBe('/wallets')
  })
})

test.describe('moving between screens', () => {
  // The chart of accounts is seen first, so that it shows whole at once when the menu opens it again: a screen that
  // still loads is shorter than the window, and the browser would put it at its top by itself.
  test('a screen opened from the menu starts at its top, and going back returns where the person was', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1280, height: 600 })
    await signIn(page, 'owner', ORGANIZATION)
    const menu = page.getByRole('navigation')
    await open(page, '/accounts', 'Accounts')
    await expect(page.getByRole('row').nth(1)).toBeVisible()
    await menu.getByRole('link', { name: 'Entries', exact: true }).click()
    await expect(page.getByRole('region', { name: 'Entries' }).getByRole('link').first()).toBeVisible()
    const bottom = await page.evaluate(() => {
      window.scrollTo(0, document.documentElement.scrollHeight)
      return window.scrollY
    })
    expect(bottom, 'the list of entries is longer than the window').toBeGreaterThan(0)
    await menu.getByRole('link', { name: 'Accounts', exact: true }).click()
    await expect(page.getByRole('heading', { level: 1, name: 'Accounts' })).toBeVisible()
    await expect(page.getByRole('row').nth(1)).toBeVisible()
    expect(
      await page.evaluate(() => document.documentElement.scrollHeight > window.innerHeight),
      'the chart of accounts is longer than the window',
    ).toBe(true)
    expect(await page.evaluate(() => window.scrollY)).toBe(0)
    await page.goBack()
    await expect(page.getByRole('heading', { level: 1, name: 'Entries' })).toBeVisible()
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBe(bottom)
  })

  // A filter is kept in the address, but it changes the list, not the screen.
  test('a filter changed further down a screen leaves the screen where it was', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 600 })
    await signIn(page, 'owner', ORGANIZATION)
    await open(page, '/reconciliation', 'Reconciliation')
    await expect(page.getByRole('region', { name: 'Settlement files' }).getByRole('row').nth(1)).toBeVisible()
    const type = page.locator('#differenceType')
    expect(
      await type.evaluate((select) => select.getBoundingClientRect().top + window.scrollY > window.innerHeight),
      'the filter of the differences is below the first screen',
    ).toBe(true)
    await type.evaluate((select) => select.scrollIntoView({ block: 'start' }))
    await type.selectOption('missing_in_ledger')
    await expect(page).toHaveURL(/type=missing_in_ledger/)
    // The select shows what the address keeps once the screen has drawn it, and with it whatever would move the page.
    await expect(type).toHaveValue('missing_in_ledger')
    await expect(type).toBeInViewport()
  })
})

/** The page as a tab that is not looked at: hidden, as the browser says it when another tab is in front. */
async function hidden(page: Page): Promise<void> {
  await page.evaluate(() => {
    Object.defineProperty(document, 'visibilityState', { value: 'hidden', configurable: true })
    // As the browser fires it: at the document, bubbling up to the window, where the panel listens.
    document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
  })
}

/** The page looked at again: visible, as when its tab comes to the front. */
async function visible(page: Page): Promise<void> {
  await page.bringToFront()
  await page.evaluate(() => {
    Object.defineProperty(document, 'visibilityState', { value: 'visible', configurable: true })
    document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
  })
}
