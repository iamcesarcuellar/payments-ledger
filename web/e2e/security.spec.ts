import { expect, test, type APIResponse } from '@playwright/test'
import { open, signIn, unique, useOrganization, write } from './helpers'

/**
 * The panel's own security. The headers of its web server and of the API behind it (ADR 163): the panel runs only its
 * own files, with no inline code, nothing from another origin and no frame of another page; types are never guessed; the
 * referrer and the browser's features are kept to what the panel needs; and strict transport is asked for only over
 * HTTPS, here or at a proxy in front that says so. The server does not name its version. The sign-in page names the
 * demo's sample account only on a local stack, as synthetic (ADR 160), every screen names its data as synthetic where a
 * person sees it, and a sample account keeps the demo's password (ADR 205). And a value made of HTML is shown as the text
 * it is (ADR 169).
 */
function header(answer: APIResponse, name: string): string | undefined {
  return answer.headersArray().find((item) => item.name.toLowerCase() === name.toLowerCase())?.value
}

function headers(answer: APIResponse, name: string): string[] {
  return answer
    .headersArray()
    .filter((item) => item.name.toLowerCase() === name.toLowerCase())
    .map((item) => item.value)
}

test('the panel’s pages carry its security headers, with no inline code allowed', async ({ request }) => {
  for (const path of ['/', '/login', '/entries']) {
    const answer = await request.get(path)
    expect(answer.status(), path).toBe(200)
    const policy = header(answer, 'Content-Security-Policy') ?? ''
    for (const directive of [
      "default-src 'none'",
      "script-src 'self'",
      "style-src 'self'",
      "connect-src 'self'",
      "frame-ancestors 'none'",
      "object-src 'none'",
      "base-uri 'none'",
    ]) {
      expect(policy, `${path}: ${directive}`).toContain(directive)
    }
    expect(policy, path).not.toContain('unsafe-inline')
    expect(policy, path).not.toContain('unsafe-eval')
    expect(header(answer, 'X-Content-Type-Options'), path).toBe('nosniff')
    expect(header(answer, 'X-Frame-Options'), path).toBe('DENY')
    expect(header(answer, 'Referrer-Policy'), path).toBe('same-origin')
    expect(header(answer, 'Cross-Origin-Opener-Policy'), path).toBe('same-origin')
    expect(header(answer, 'Permissions-Policy'), path).toContain('camera=()')
    expect(header(answer, 'Strict-Transport-Security'), `${path} over plain HTTP`).toBeUndefined()
    expect(header(answer, 'Server'), path).toBe('nginx')
  }
})

test('strict transport is asked for once a proxy in front says the request came over HTTPS', async ({ request }) => {
  const page = await request.get('/', { headers: { 'X-Forwarded-Proto': 'https' } })
  expect(header(page, 'Strict-Transport-Security')).toBe('max-age=31536000')
  const api = await request.get('/api/v1/auth/settings', { headers: { 'X-Forwarded-Proto': 'https' } })
  expect(headers(api, 'Strict-Transport-Security')).toEqual(['max-age=31536000'])
})

test('on a local stack, the sign-in page names the sample account as synthetic', async ({ page, request }) => {
  const settings = (await (await request.get('/api/v1/auth/settings')).json()) as { sampleAccounts: boolean }
  expect(settings.sampleAccounts, 'the stack under test runs as a local stack').toBe(true)
  await page.goto('/login')
  await expect(
    page.getByText('Synthetic sample account of this local stack: demo@example.com, with the password “password”.'),
  ).toBeVisible()
})

test('every screen names its data as synthetic in sight, in a low window and with a narrow screen’s menu closed', async ({
  page,
}) => {
  await signIn(page, 'owner', 'Demo Wallet SAS')
  for (const size of [
    { width: 1280, height: 560 },
    { width: 390, height: 700 },
  ]) {
    await page.setViewportSize(size)
    await open(page, '/entries', 'Entries')
    await expect(
      page.getByText('Synthetic demo data', { exact: true }),
      `${String(size.width)} × ${String(size.height)} pixels`,
    ).toBeInViewport()
  }
})

test('the API’s answers through the panel carry the API’s own policy, once', async ({ request }) => {
  const answer = await request.get('/api/v1/auth/settings')
  expect(answer.status()).toBe(200)
  expect(headers(answer, 'Content-Security-Policy')).toEqual([
    "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
  ])
  expect(headers(answer, 'X-Content-Type-Options')).toEqual(['nosniff'])
  expect(headers(answer, 'Referrer-Policy')).toEqual(['no-referrer'])
  expect(header(answer, 'Strict-Transport-Security')).toBeUndefined()
})

// The panel inserts no HTML that comes from data (ADR 169): a name made of markup is shown as the text it is, and
// nothing of it becomes an element or runs.
test('a sample account keeps the demo’s password: the panel says why, and nothing changes', async ({ page }) => {
  await signIn(page, 'viewer')
  await open(page, '/password', 'Change your password')
  const next = `a synthetic phrase ${unique('next')}`
  await page.locator('#currentPassword').fill('password')
  await page.locator('#newPassword').fill(next)
  await page.locator('#newPasswordAgain').fill(next)
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(
    page.getByText(
      'The sample accounts keep the password the demo publishes. Register an account of your own to choose one.',
    ),
  ).toBeVisible()
})

test('a name made of HTML is shown as the text it is, and nothing of it runs', async ({ page }) => {
  await signIn(page, 'owner')
  const organization = await useOrganization(page, 'Demo Marketplace SAS')
  const name = `<img src=x onerror="document.title='ran'"><b>${unique('Synthetic')}</b>`
  const wallet = await write(
    page,
    '/wallets',
    { holder: { kind: 'customer', externalReference: unique('SYN'), name }, currency: 'COP' },
    organization,
    unique('wallet'),
  )
  await open(page, `/wallets/${wallet.id as string}`, name)
  await expect(page.locator('main img[src="x"]')).toHaveCount(0)
  await expect(page.locator('main b')).toHaveCount(0)
  expect(await page.title()).not.toBe('ran')
})
