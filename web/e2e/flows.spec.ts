import { expect, test, type Page } from '@playwright/test'
import {
  accountNumber,
  confirm,
  documentNumber,
  mobileNumber,
  noteSecrets,
  open,
  personPage,
  signIn,
  unique,
} from './helpers'

/** How many payments the dashboard says were received today, in its activity table. */
async function paymentsReceivedToday(page: Page): Promise<number> {
  await open(page, '/', 'Dashboard')
  const today = page
    .getByRole('row', { name: /Payments received/ })
    .getByRole('cell')
    .first()
  await expect(today).toBeVisible()
  const text = (await today.textContent()) ?? ''
  return Number(/(\d[\d,]*) operations?/.exec(text)?.[1]?.replace(/,/g, '') ?? 'NaN')
}

/**
 * The panel's critical paths, in a browser, against the stack under test with its demo data (ADR 146): signing in; a
 * wallet created; a payment received from the simulator and seen on the dashboard and in its trail; refunded; a payout
 * requested and its batch closed; an adjustment proposed by one person and approved by another; a token whose secret is
 * shown once; the ledger sealed and verified; a viewer who sees no action they cannot do; and a person who changes their
 * own password.
 */
test.describe.configure({ mode: 'serial' })

test('signing in opens the dashboard of the person’s organization', async ({ page }) => {
  await signIn(page, 'owner', 'Demo Wallet SAS')
  await expect(page.getByRole('heading', { level: 1, name: 'Dashboard' })).toBeVisible()
  await expect(page.getByText('Demo Wallet SAS').first()).toBeVisible()
})

test('a wallet receives a payment through the simulator, is refunded, and pays out through a batch', async ({
  page,
}) => {
  await signIn(page, 'owner', 'Demo Wallet SAS')
  const reference = unique('CUS')
  const name = `Synthetic customer ${reference}`

  // A new wallet.
  await open(page, '/wallets', 'Wallets')
  await page.getByRole('button', { name: 'New wallet' }).click()
  await page.locator('#newWalletKind').selectOption('customer')
  await page.locator('#newWalletCurrency').selectOption('COP')
  await page.locator('#newWalletName').fill(name)
  await page.locator('#newWalletReference').fill(reference)
  await page.getByRole('button', { name: 'Create wallet' }).click()
  await expect(page.getByRole('heading', { level: 1, name })).toBeVisible()
  const wallet = page.url()

  // Its holder's document and a mobile key at the rail.
  await page.locator('#documentType').selectOption('cc')
  await page.locator('#documentNumber').fill(documentNumber())
  await page.getByRole('button', { name: 'Save document' }).click()
  const key = mobileNumber()
  await page.locator('#keyType').selectOption('mobile')
  await page.locator('#keyValue').fill(key)
  await page.getByRole('button', { name: 'Register key' }).click()
  await expect(page.getByText(key, { exact: true })).toBeVisible()

  // A payment from the simulator, to that key; the dashboard counts the payments received today before it.
  const before = await paymentsReceivedToday(page)
  await open(page, '/simulator', 'Simulator')
  await page.locator('#simKeyType').selectOption('mobile')
  await page.locator('#simKeyValue').fill(key)
  await page.getByRole('button', { name: 'Look up the payee' }).click()
  await page.locator('#simAmount').fill('250000')
  await page.locator('#simPayer').fill('Synthetic payer')
  await page.getByRole('button', { name: 'Send payment' }).click()
  await confirm(page, /^Send COP 250,000\.00 to /)
  await expect(page.getByText('COP 250,000.00 settled.')).toBeVisible()

  // On the dashboard, once the movements projection has it, and in the payments, with its trail.
  await expect.poll(() => paymentsReceivedToday(page), { timeout: 60_000 }).toBe(before + 1)
  await open(page, '/payments', 'Payments')
  await page.getByRole('link', { name: 'Synthetic payer' }).first().click()
  await expect(page.getByRole('heading', { level: 1, name: 'Payment from Synthetic payer' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Trail' })).toBeVisible()
  await expect(page.getByText(name).first()).toBeVisible()

  // Refunded in part.
  await page.getByRole('button', { name: 'Refund', exact: true }).click()
  await page.locator('#refundAmount').fill('40000')
  await page.getByRole('button', { name: 'Refund', exact: true }).last().click()
  await confirm(page, 'Refund COP 40,000.00 to the payer?')
  await expect(page.getByText('COP 40,000.00').first()).toBeVisible()

  // A payout to a bank account, and its batch closed.
  await page.goto(wallet)
  await page.locator('#destinationBank').selectOption('9001')
  await page.locator('#destinationType').selectOption('savings')
  await page.locator('#destinationNumber').fill(accountNumber())
  await page.getByRole('button', { name: 'Add the account' }).click()
  await page.locator('#payoutAmount').fill('100000')
  await page.getByRole('button', { name: 'Request the payout' }).click()
  await confirm(page, 'Request a payout of COP 100,000.00? It leaves the wallet now.')
  await expect(page.getByText('Payout of COP 100,000.00 requested.')).toBeVisible()
  await open(page, '/payouts', 'Payouts')
  await page.getByRole('button', { name: 'Close the batch now' }).click()
  await confirm(page, /^Close the batch now\?/)
  await expect(page.getByText(/closed with \d+ payouts?\.$/)).toBeVisible()
})

test('an adjustment proposed by one person is approved by another', async ({ browser }) => {
  const operator = await personPage(browser, 'operator')
  await open(operator, '/reconciliation', 'Reconciliation')
  await operator
    .getByRole('region', { name: 'Differences' })
    .locator('a[href*="/reconciliation/differences/"]')
    .first()
    .click()
  await operator.waitForURL(/\/reconciliation\/differences\//)
  const difference = operator.url()
  await operator.locator('#adjustmentNote').fill('A synthetic note of the proposal')
  await operator.getByRole('button', { name: 'Propose adjustment' }).click()
  await expect(operator.getByRole('button', { name: 'Withdraw my proposal' })).toBeVisible()

  const admin = await personPage(browser, 'admin')
  await admin.goto(difference)
  await admin.locator('#adjustmentNote').fill('A synthetic note of the approval')
  await admin.getByRole('button', { name: 'Approve and record' }).click()
  await confirm(admin, 'Approve this adjustment and record its entry now?')
  await expect(admin.getByText('Closed').first()).toBeVisible()
  // Their pages are not the test's own, which it closes by itself: they would stay open, and in memory, until the last test.
  await operator.context().close()
  await admin.context().close()
})

test('a token’s secret is shown once, when it is created', async ({ page }) => {
  await signIn(page, 'owner')
  await open(page, '/tokens', 'Tokens')
  await page.getByRole('button', { name: 'New token' }).click()
  const name = unique('panel-token')
  await page.locator('#tokenName').fill(name)
  await page.locator('[id="scope-payments.view"]').check()
  await page.getByRole('button', { name: 'Create token' }).click()
  await expect(page.getByText(`Token “${name}” created. Copy its secret now:`)).toBeVisible()
  const secret = page.getByText(/^plt_[A-Za-z0-9_-]{43}$/)
  await expect(secret).toBeVisible()
  const shown = await secret.textContent()
  noteSecrets(shown)
  await page.reload()
  await expect(page.getByRole('row').filter({ hasText: name })).toHaveCount(1)
  await expect(page.getByText(shown ?? 'plt_')).toHaveCount(0)
})

test('the ledger is sealed now and its chain verifies', async ({ page }) => {
  await signIn(page, 'owner')
  await open(page, '/seals', 'Seals')
  await page.getByRole('button', { name: 'Seal now' }).click()
  await expect(page.getByText(/(seals? made\.|no seal was made\.)$/)).toBeVisible()
  await page.getByRole('button', { name: 'Verify' }).click()
  await expect(page.getByText(/^The chain is intact:/)).toBeVisible()
})

test('a viewer sees no action they cannot do', async ({ page }) => {
  await signIn(page, 'viewer')
  await expect(page.getByRole('link', { name: 'Tokens' })).toHaveCount(0)
  const writes = [
    ['/accounts', 'Accounts', ['New account']],
    ['/wallets', 'Wallets', ['New wallet']],
    ['/entries', 'Entries', ['New entry']],
    ['/holds', 'Holds', ['New hold']],
    ['/payouts', 'Payouts', ['Close the batch now']],
    ['/pricing', 'Pricing', ['New tariff', 'Remove the fee', 'New rate', 'New rule', 'New schedule']],
    ['/reconciliation', 'Reconciliation', ['Read the mailbox now']],
    ['/seals', 'Seals', ['Seal now', 'Verify']],
    ['/health', 'System health', ['Evaluate now']],
    ['/webhooks', 'Webhooks', ['New webhook']],
  ] as const
  for (const [path, heading, buttons] of writes) {
    await open(page, path, heading)
    for (const button of buttons) {
      await expect(page.getByRole('button', { name: button }), `${button} on ${path}`).toHaveCount(0)
    }
  }
  await open(page, '/wallets', 'Wallets')
  await page.getByRole('region', { name: 'Wallets' }).getByRole('link').first().click()
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  for (const button of ['Close wallet', 'Place a hold', 'Register key', 'Request the payout', 'Save document']) {
    await expect(page.getByRole('button', { name: button }), `${button} on a wallet`).toHaveCount(0)
  }
  await open(page, '/payments', 'Payments')
  await page.getByRole('region', { name: 'Payments' }).getByRole('link').first().click()
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  for (const button of ['Refund', 'Return']) {
    await expect(page.getByRole('button', { name: button, exact: true }), `${button} on a payment`).toHaveCount(0)
  }
})

test('a person changes their own password from the account menu, and signs in with the new one', async ({ page }) => {
  const email = `${unique('person')}@example.test`
  const first = `a synthetic phrase ${unique('first')}`
  const next = `another synthetic phrase ${unique('next')}`
  noteSecrets(first, next)
  await page.goto('/register')
  await page.locator('#displayName').fill('Synthetic person')
  await page.locator('#email').fill(email)
  await page.locator('#password').fill(first)
  await page.locator('#organizationName').fill(unique('Synthetic organization'))
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeAttached()
  await page.getByRole('button', { name: 'Account menu' }).click()
  await page.getByRole('menuitem', { name: 'Change password' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Change your password' })).toBeVisible()
  await page.locator('#currentPassword').fill('not the current password')
  await page.locator('#newPassword').fill(next)
  await page.locator('#newPasswordAgain').fill(next)
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(page.getByText('The current password is not correct. Your password did not change.')).toBeVisible()
  await page.locator('#currentPassword').fill(first)
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(page.getByText('Your password was changed. Any other session of yours has ended.')).toBeVisible()
  await page.getByRole('button', { name: 'Account menu' }).click()
  await page.getByRole('menuitem', { name: 'Sign out' }).click()
  await page.locator('#email').fill(email)
  await page.locator('#password').fill(next)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeAttached()
})
