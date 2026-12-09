import { expect, type Locator, type Page } from '@playwright/test'
import { Film } from './film'
import { note } from './picture'
import { says, TEXTS } from './run'
import {
  card,
  caughtUp,
  differenceOf,
  fillSignIn,
  go,
  inMenu,
  paymentFrom,
  paymentOpened,
  signedIn,
  signIn,
} from './stage'

/** Who sends the payment that the GIF is of, in the run's language. */
const PAYER = TEXTS.demo.newPayer

/** Where the dialog that asks for a confirmation is confirmed. */
function confirmation(page: Page): Locator {
  return page.getByRole('alertdialog').getByRole('button', { name: says('confirm.ok'), exact: true })
}

/** In an operation's net effect on every account, what says that its debits equal its credits. */
function balanced(page: Page): Locator {
  return page
    .locator('section[aria-labelledby="trail-net"]')
    .getByRole('listitem')
    .filter({ hasText: says('tAccount.balanced') })
}

/** The front page's GIF: a payment arrives, pays its fee and its taxes, and everything balances. The last picture stays. */
async function paymentArrives(page: Page): Promise<void> {
  const film = new Film(page, 'payment-arrives', { left: 272, width: 992, height: 608, band: 80 }, 20)
  await signIn(page)
  await go(page, 'simulator')
  const form = card(page, says('simulator.send.title'))
  await page.locator('#simKeyValue').fill('3995550201')
  await form.getByRole('button', { name: says('simulator.send.check'), exact: true }).click()
  await page.locator('#simAmount').fill('200000')
  await page.locator('#simPayer').fill(PAYER)
  await film.scroll(form, 'at once')

  film.title('arrives')
  const send = form.getByRole('button', { name: says('simulator.send.submit'), exact: true })
  await film.hold(1.4, send)
  await film.click(send)
  await film.hold(0.8, page.getByRole('alertdialog'))
  await film.click(confirmation(page))
  // The status says the amount inside its sentence, in either language: what is around it is what is looked for.
  const around = says('simulator.outcome.settled', { amount: '\u0000' }).split('\u0000')
  const settled = new RegExp(around.map((part) => part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('.+'))
  await film.hold(1.2, form.getByRole('status').filter({ hasText: settled }))

  // The rail says that it settled; the ledger completes the payment when the rail tells it so, a moment later.
  const arrived = page.getByRole('row').filter({ hasText: PAYER }).first()
  await expect(async () => {
    await go(page, 'wallets')
    await go(page, 'payments')
    await expect(arrived).toContainText(says('paymentStatuses.completed'), { timeout: 2_000 })
  }).toPass({ timeout: 30_000 })
  film.title('charged')
  await film.scroll(page.locator('body'), 'at once')
  await film.hold(0.9, arrived)
  await film.click(paymentFrom(page, PAYER))
  await paymentOpened(page, PAYER)
  const charges = card(page, says('charges.title'))
  await film.scroll(charges, 'at once')
  await film.hold(2.8, charges)

  film.title('balanced')
  await film.scroll(page.locator('#trail-net'), 'at once')
  await film.hold(4.6, page.locator('#trail-net'), balanced(page))
  film.end()
  note(page, 'payment-arrives', [{ file: 'payment-arrives.gif', themes: ['light', 'dark'] }])
}

/** The video: what whoever comes for the first time goes through, with the front page's five things in their order. */
async function tour(page: Page): Promise<void> {
  const film = new Film(page, 'tour', { left: 0, width: 1280, height: 632, band: 88 }, 30)
  const toTop = () => film.scroll(page.locator('body'), 'at once')
  await film.card('opening', 8)

  film.title('sign-in')
  const enter = await fillSignIn(page)
  await film.hold(2.3, enter)
  await film.click(enter)
  await signedIn(page)
  film.title('dashboard')
  await expect(card(page, says('dashboard.position.title'))).toBeVisible()
  await film.hold(3)
  await film.scroll(page.locator('#dashboard-balance'))
  await film.hold(2.5)

  film.title('charged')
  await film.click(inMenu(page, 'payments'))
  await expect(paymentFrom(page)).toBeVisible()
  await toTop()
  await film.hold(1)
  await film.scroll(paymentFrom(page))
  await film.click(paymentFrom(page))
  await paymentOpened(page)
  await toTop()
  await film.hold(1)
  const charges = card(page, says('charges.title'))
  await film.scroll(charges)
  await film.hold(3, charges)
  film.title('balanced')
  await film.scroll(page.locator('#trail-net'))
  await film.hold(4, page.locator('#trail-net'), balanced(page))

  film.title('one-effect')
  await film.drawing('drawings/one-effect.svg', 7)
  film.title('consumers')
  await go(page, 'health')
  await caughtUp(page)
  await film.scroll(card(page, says('health.outbox.title')), 'at once')
  await film.hold(4.5, card(page, says('health.consumers.title')))

  film.title('reconciliation')
  await go(page, 'reconciliation')
  await toTop()
  const proof = card(page, says('reconciliation.proof.title'))
  await film.hold(4.7, proof)
  await film.scroll(card(page, says('reconciliation.differences.title')))
  await film.hold(1.8)
  await film.click(differenceOf(page, 'duplicate'))
  film.title('approved')
  const name = says('reconciliation.differenceTypes.duplicate')
  await expect(page.getByRole('heading', { level: 1, name, exact: true })).toBeVisible()
  await toTop()
  await film.hold(1.5)
  const entry = card(page, says('reconciliation.difference.entry'))
  const decision = card(page, says('reconciliation.actions.decideTitle'))
  await film.scroll(entry)
  await film.hold(2.5, entry, decision)
  await film.click(decision.getByRole('button', { name: says('reconciliation.actions.approve'), exact: true }))
  await film.hold(0.8, page.getByRole('alertdialog'))
  await film.click(confirmation(page))
  const closed = page.getByText(says('reconciliation.differenceStates.adjusted'), { exact: true })
  await expect(closed).toBeVisible()
  await toTop()
  await film.hold(1.8, closed)
  film.title('unexplained')
  await go(page, 'reconciliation')
  await toTop()
  await expect(proof.getByText(says('reconciliation.proof.openDifferences', { count: 2 }))).toBeVisible()
  await film.hold(3.5, proof)

  film.title('version')
  await film.drawing('drawings/version-measured.svg', 8)
  film.title('measured')
  await film.drawing('performance/charts/accounts.svg', 9)
  await film.card('closing', 4.5)
  film.end()
}

/** The films by their scene, and the window that each one is of. */
export const FILMS = {
  tour: { film: tour, window: { width: 1280, height: 720 } },
  'payment-arrives': { film: paymentArrives, window: { width: 1280, height: 688 } },
}
