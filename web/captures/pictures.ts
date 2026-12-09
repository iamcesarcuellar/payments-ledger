import { expect, type Locator, type Page } from '@playwright/test'
import { says } from './run'
import { card, caughtUp, go, openDifference, openPayment } from './stage'

/** What each picture shows: the scene opens it as a person does, and gives its elements, or none for the whole window. */
export const PICTURES: Record<string, (page: Page) => Promise<Locator[]>> = {
  /** What asks for attention and where the money is: the window ends where the position does. */
  dashboard: async (page) => {
    await go(page, 'dashboard')
    const asks = (kind: string, count: number) => says(`dashboard.attention.kinds.${kind}`, { count })
    await expect(page.getByRole('link', { name: asks('differences_open', 3) })).toBeVisible()
    await expect(page.getByRole('link', { name: asks('adjustments_pending', 1) })).toBeVisible()
    const position = card(page, says('dashboard.position.title'))
    const end = await position.evaluate((node) => node.getBoundingClientRect().bottom)
    await page.setViewportSize({ width: 1280, height: Math.round(end) + 12 })
    return []
  },

  /** What one payment was charged, line by line, and what its merchant received. */
  payment: async (page) => {
    await openPayment(page)
    return [card(page, says('charges.title'))]
  },

  /** The entry of that payment, in T accounts. */
  't-accounts': async (page) => {
    await openPayment(page)
    await page
      .getByRole('link', { name: says('payment.openEntry'), exact: true })
      .first()
      .click()
    await page.getByText(says('entry.views.t'), { exact: true }).click()
    const lines = card(page, says('entry.lines'))
    await expect(lines.locator('figure')).toHaveCount(5)
    await expect(lines.getByText(says('tAccount.balanced'), { exact: true })).toBeVisible()
    return [lines]
  },

  /**
   * A merchant's settlement: its summary, without the list of every operation, which comes right under it. It begins on a day that is
   * written, because on its own it begins on the first one of the month that it is.
   */
  settlement: async (page) => {
    await go(page, 'wallets')
    await page.getByRole('link', { name: 'Flores Demo Santa Elena' }).click()
    await page.locator('#settlementFrom').fill('2026-12-01')
    const settlement = card(page, says('settlement.title'))
    await expect(settlement.getByText(says('settlement.paymentsTitle', { count: 6 }))).toBeVisible()
    return [
      settlement.locator(':scope > div').first(),
      settlement.locator(':scope > div').nth(1).locator(':scope > *').last(),
    ]
  },

  /** The proof of balance, the files and the differences that are open. */
  reconciliation: async (page) => {
    await go(page, 'reconciliation')
    const [proof, files, differences] = ['proof', 'files', 'differences'].map((part) =>
      card(page, says(`reconciliation.${part}.title`)),
    ) as [Locator, Locator, Locator]
    await expect(proof.getByText(says('reconciliation.proof.openDifferences', { count: 3 }))).toBeVisible()
    await expect(files.getByRole('row')).toHaveCount(4)
    await expect(differences.getByRole('row')).toHaveCount(4)
    return [proof, files, differences]
  },

  /** A difference that an entry closed: one person proposed it, and another one approved it. */
  difference: async (page) => {
    await go(page, 'reconciliation')
    await page.locator('#differenceStatus').selectOption('closed')
    const heading = await openDifference(page, 'amount_mismatch')
    await expect(page.getByText(says('reconciliation.differenceStates.adjusted'), { exact: true })).toBeVisible()
    const adjustments = card(page, says('reconciliation.difference.adjustments'))
    const approved = says('reconciliation.difference.decidedBy.approved', { name: 'Santiago Ochoa' })
    await expect(adjustments.getByText(approved)).toBeVisible()
    return [heading, card(page, says('reconciliation.difference.entry')), adjustments]
  },

  /** The events that wait, and how far behind each consumer is: nothing, and not at all. */
  health: async (page) => {
    await go(page, 'health')
    await caughtUp(page)
    return [page.locator('#health-system'), card(page, says('health.projections.title'))]
  },

  /** A payment to send, and the faults to switch on. */
  simulator: async (page) => {
    await go(page, 'simulator')
    const faults = card(page, says('simulator.faults.title'))
    await expect(faults.getByRole('combobox')).toHaveCount(6)
    return [card(page, says('simulator.send.title')), faults]
  },
}
