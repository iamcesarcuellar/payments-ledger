/**
 * Every surface the mechanical check of the interface walks (ADR 147): each route of the router, each confirmation of the
 * shared dialog (by the translation key of its question), and the four states of the screens that read. A unit test
 * compares these lists with the router and the code (surfaces.test.ts): a route or a dialog the check does not walk
 * fails it.
 */

/** The routes, as the router writes them; '/' is the index. */
export const ROUTES = [
  '/login',
  '/register',
  '/',
  'accounts',
  'accounts/:accountId',
  'wallets',
  'wallets/:walletId',
  'reports/withholding-summary',
  'entries',
  'entries/new',
  'entries/:entryId',
  'holds',
  'holds/:holdId',
  'payments',
  'payments/:paymentId',
  'payouts',
  'payouts/batches',
  'payouts/batches/:batchId',
  'payouts/:payoutId',
  'pricing',
  'reconciliation',
  'reconciliation/settlement-files/:fileId',
  'reconciliation/differences/:differenceId',
  'reconciliation/adjustments/:adjustmentId',
  'reports',
  'health',
  'seals',
  'seals/:number',
  'tokens',
  'security',
  'webhooks',
  'webhooks/:webhookId',
  'simulator',
  'organization',
  'password',
  'organizations/new',
  '*',
] as const

/** The confirmations of the shared dialog, by the key of their question. */
export const DIALOGS = [
  'accounts.closeConfirm',
  'wallet.closeConfirm',
  'entry.reverseTitle',
  'hold.releaseConfirm',
  'payment.returnConfirm',
  'refunds.confirm',
  'payout.cancelConfirm',
  'payouts.closeNow.confirm',
  'pricing.fee.removeConfirm',
  'merchantPricing.fee.removeConfirm',
  'merchantPricing.release.removeConfirm',
  'walletKeys.cancelConfirm',
  'destinations.deactivateConfirm',
  'requestPayout.confirm',
  'webhook.disableConfirm',
  'webhook.rotateConfirm',
  'organization.removeConfirm',
  'organization.cancelInvitationConfirm',
  'reconciliation.actions.approveConfirm',
  'simulator.send.confirm',
  'simulator.bank.day.confirm',
  'simulator.settlement.day.confirm',
] as const

/** The widths the check measures, in CSS pixels: three of a desktop and one of a phone. */
export const WIDTHS = [1280, 1440, 1920, 390] as const
