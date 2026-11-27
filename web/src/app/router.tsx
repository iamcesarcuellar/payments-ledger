import { createBrowserRouter } from 'react-router'
import { AccountPage } from '@/pages/account-page'
import { AccountsPage } from '@/pages/accounts-page'
import { EntriesPage } from '@/pages/entries-page'
import { EntryPage } from '@/pages/entry-page'
import { HoldPage } from '@/pages/hold-page'
import { HoldsPage } from '@/pages/holds-page'
import { HomePage } from '@/pages/home-page'
import { LoginPage } from '@/pages/login-page'
import { NewEntryPage } from '@/pages/new-entry-page'
import { NewOrganizationPage } from '@/pages/new-organization-page'
import { NotFoundPage } from '@/pages/not-found-page'
import { OrganizationPage } from '@/pages/organization-page'
import { PaymentPage } from '@/pages/payment-page'
import { PaymentsPage } from '@/pages/payments-page'
import { PayoutBatchPage } from '@/pages/payout-batch-page'
import { PayoutBatchesPage } from '@/pages/payout-batches-page'
import { PayoutPage } from '@/pages/payout-page'
import { PayoutsPage } from '@/pages/payouts-page'
import { PricingPage } from '@/pages/pricing-page'
import { DifferencePage, ResolutionRedirect } from '@/pages/difference-page'
import { ReconciliationFilePage } from '@/pages/reconciliation-file-page'
import { ReconciliationPage } from '@/pages/reconciliation-page'
import { RegisterPage } from '@/pages/register-page'
import { ReportsPage } from '@/pages/reports-page'
import { SealsPage } from '@/pages/seals-page'
import { TokensPage } from '@/pages/tokens-page'
import { SimulatorPage } from '@/pages/simulator-page'
import { WalletPage } from '@/pages/wallet-page'
import { WalletsPage } from '@/pages/wallets-page'
import { WebhookPage } from '@/pages/webhook-page'
import { WebhooksPage } from '@/pages/webhooks-page'
import { WithholdingSummaryPage } from '@/pages/withholding-summary-page'
import { RequireAuth } from './require-auth'

export const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  { path: '/register', element: <RegisterPage /> },
  {
    element: <RequireAuth />,
    children: [
      { index: true, element: <HomePage /> },
      { path: 'accounts', element: <AccountsPage /> },
      { path: 'accounts/:accountId', element: <AccountPage /> },
      { path: 'wallets', element: <WalletsPage /> },
      { path: 'wallets/:walletId', element: <WalletPage /> },
      { path: 'wallets/:walletId/withholding-summaries/:year', element: <WithholdingSummaryPage /> },
      { path: 'entries', element: <EntriesPage /> },
      { path: 'entries/new', element: <NewEntryPage /> },
      { path: 'entries/:entryId', element: <EntryPage /> },
      { path: 'holds', element: <HoldsPage /> },
      { path: 'holds/:holdId', element: <HoldPage /> },
      { path: 'payments', element: <PaymentsPage /> },
      { path: 'payments/:paymentId', element: <PaymentPage /> },
      { path: 'payouts', element: <PayoutsPage /> },
      { path: 'payouts/batches', element: <PayoutBatchesPage /> },
      { path: 'payouts/batches/:batchId', element: <PayoutBatchPage /> },
      { path: 'payouts/:payoutId', element: <PayoutPage /> },
      { path: 'pricing', element: <PricingPage /> },
      { path: 'reconciliation', element: <ReconciliationPage /> },
      { path: 'reconciliation/files/:fileId', element: <ReconciliationFilePage /> },
      { path: 'reconciliation/differences/:differenceId', element: <DifferencePage /> },
      { path: 'reconciliation/resolutions/:resolutionId', element: <ResolutionRedirect /> },
      { path: 'reports', element: <ReportsPage /> },
      { path: 'seals', element: <SealsPage /> },
      { path: 'tokens', element: <TokensPage /> },
      { path: 'webhooks', element: <WebhooksPage /> },
      { path: 'webhooks/:webhookId', element: <WebhookPage /> },
      { path: 'simulator', element: <SimulatorPage /> },
      { path: 'organization', element: <OrganizationPage /> },
      { path: 'organizations/new', element: <NewOrganizationPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
