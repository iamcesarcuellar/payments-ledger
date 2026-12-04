import type { ComponentType } from 'react'
import { createBrowserRouter, type RouteObject } from 'react-router'
import { LoadingState, PageCrash } from '@/components/ui/states'
import { RequireAuth } from './require-auth'

/**
 * Every page is loaded when it is first visited (ADR 120): the start of the panel brings the shell, the session and the
 * active organization, never the simulator nor a screen nobody opened.
 */
function page(load: () => Promise<{ Component: ComponentType }>): Pick<RouteObject, 'lazy'> {
  return { lazy: load }
}

function InitialLoading() {
  return <LoadingState className="p-10" />
}

// A page that fails while it is shown answers in the panel's own words (PageCrash), never with the router's own screen.
export const router = createBrowserRouter([
  {
    path: '/login',
    HydrateFallback: InitialLoading,
    errorElement: <PageCrash />,
    ...page(() => import('@/pages/login-page').then((module) => ({ Component: module.LoginPage }))),
  },
  {
    path: '/register',
    HydrateFallback: InitialLoading,
    errorElement: <PageCrash />,
    ...page(() => import('@/pages/register-page').then((module) => ({ Component: module.RegisterPage }))),
  },
  {
    element: <RequireAuth />,
    HydrateFallback: InitialLoading,
    errorElement: <PageCrash />,
    children: [
      { index: true, ...page(() => import('@/pages/home-page').then((module) => ({ Component: module.HomePage }))) },
      {
        path: 'accounts',
        ...page(() => import('@/pages/accounts-page').then((module) => ({ Component: module.AccountsPage }))),
      },
      {
        path: 'accounts/:accountId',
        ...page(() => import('@/pages/account-page').then((module) => ({ Component: module.AccountPage }))),
      },
      {
        path: 'wallets',
        ...page(() => import('@/pages/wallets-page').then((module) => ({ Component: module.WalletsPage }))),
      },
      {
        path: 'wallets/:walletId',
        ...page(() => import('@/pages/wallet-page').then((module) => ({ Component: module.WalletPage }))),
      },
      {
        path: 'reports/withholding-summary',
        ...page(() =>
          import('@/pages/withholding-summary-page').then((module) => ({ Component: module.WithholdingSummaryPage })),
        ),
      },
      {
        path: 'entries',
        ...page(() => import('@/pages/entries-page').then((module) => ({ Component: module.EntriesPage }))),
      },
      {
        path: 'entries/new',
        ...page(() => import('@/pages/new-entry-page').then((module) => ({ Component: module.NewEntryPage }))),
      },
      {
        path: 'entries/:entryId',
        ...page(() => import('@/pages/entry-page').then((module) => ({ Component: module.EntryPage }))),
      },
      {
        path: 'holds',
        ...page(() => import('@/pages/holds-page').then((module) => ({ Component: module.HoldsPage }))),
      },
      {
        path: 'holds/:holdId',
        ...page(() => import('@/pages/hold-page').then((module) => ({ Component: module.HoldPage }))),
      },
      {
        path: 'payments',
        ...page(() => import('@/pages/payments-page').then((module) => ({ Component: module.PaymentsPage }))),
      },
      {
        path: 'payments/:paymentId',
        ...page(() => import('@/pages/payment-page').then((module) => ({ Component: module.PaymentPage }))),
      },
      {
        path: 'payouts',
        ...page(() => import('@/pages/payouts-page').then((module) => ({ Component: module.PayoutsPage }))),
      },
      {
        path: 'payouts/batches',
        ...page(() =>
          import('@/pages/payout-batches-page').then((module) => ({ Component: module.PayoutBatchesPage })),
        ),
      },
      {
        path: 'payouts/batches/:batchId',
        ...page(() => import('@/pages/payout-batch-page').then((module) => ({ Component: module.PayoutBatchPage }))),
      },
      {
        path: 'payouts/:payoutId',
        ...page(() => import('@/pages/payout-page').then((module) => ({ Component: module.PayoutPage }))),
      },
      {
        path: 'pricing',
        ...page(() => import('@/pages/pricing-page').then((module) => ({ Component: module.PricingPage }))),
      },
      {
        path: 'reconciliation',
        ...page(() =>
          import('@/pages/reconciliation-page').then((module) => ({ Component: module.ReconciliationPage })),
        ),
      },
      {
        path: 'reconciliation/settlement-files/:fileId',
        ...page(() =>
          import('@/pages/reconciliation-file-page').then((module) => ({ Component: module.ReconciliationFilePage })),
        ),
      },
      {
        path: 'reconciliation/differences/:differenceId',
        ...page(() => import('@/pages/difference-page').then((module) => ({ Component: module.DifferencePage }))),
      },
      {
        path: 'reconciliation/adjustments/:adjustmentId',
        ...page(() => import('@/pages/difference-page').then((module) => ({ Component: module.AdjustmentRedirect }))),
      },
      {
        path: 'reports',
        ...page(() => import('@/pages/reports-page').then((module) => ({ Component: module.ReportsPage }))),
      },
      {
        path: 'health',
        ...page(() => import('@/pages/health-page').then((module) => ({ Component: module.HealthPage }))),
      },
      {
        path: 'seals',
        ...page(() => import('@/pages/seals-page').then((module) => ({ Component: module.SealsPage }))),
      },
      {
        path: 'seals/:number',
        ...page(() => import('@/pages/seal-page').then((module) => ({ Component: module.SealPage }))),
      },
      {
        path: 'tokens',
        ...page(() => import('@/pages/tokens-page').then((module) => ({ Component: module.TokensPage }))),
      },
      {
        path: 'security',
        ...page(() =>
          import('@/pages/security-trail-page').then((module) => ({ Component: module.SecurityTrailPage })),
        ),
      },
      {
        path: 'webhooks',
        ...page(() => import('@/pages/webhooks-page').then((module) => ({ Component: module.WebhooksPage }))),
      },
      {
        path: 'webhooks/:webhookId',
        ...page(() => import('@/pages/webhook-page').then((module) => ({ Component: module.WebhookPage }))),
      },
      {
        path: 'simulator',
        ...page(() => import('@/pages/simulator-page').then((module) => ({ Component: module.SimulatorPage }))),
      },
      {
        path: 'organization',
        ...page(() => import('@/pages/organization-page').then((module) => ({ Component: module.OrganizationPage }))),
      },
      {
        path: 'password',
        ...page(() => import('@/pages/password-page').then((module) => ({ Component: module.PasswordPage }))),
      },
      {
        path: 'organizations/new',
        ...page(() =>
          import('@/pages/new-organization-page').then((module) => ({ Component: module.NewOrganizationPage })),
        ),
      },
      {
        path: '*',
        ...page(() => import('@/pages/not-found-page').then((module) => ({ Component: module.NotFoundPage }))),
      },
    ],
  },
])
