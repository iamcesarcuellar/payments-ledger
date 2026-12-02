import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, Lock } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountMovementsCard } from '@/components/account-movements'
import { AccountStatementCard } from '@/components/account-statement'
import { MerchantSettlementCard } from '@/components/merchant-settlement'
import { DetailList } from '@/components/detail-list'
import { MerchantPricingCard, WithholdingSummaryCard } from '@/components/merchant-pricing'
import { Money } from '@/components/money'
import { NewHoldForm } from '@/components/new-hold-form'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { StatusBadge } from '@/components/status-badge'
import { WalletDocumentCard, WalletKeysCard, WalletQrCard } from '@/components/wallet-payments'
import { RequestPayoutCard, WalletDestinationsCard } from '@/components/wallet-payouts'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { accountName } from '@/lib/accounts'
import { api } from '@/lib/api'
import { formatDate } from '@/lib/format'
import { handler } from '@/lib/handler'
import { queryKeys, useAccounts, useWallet } from '@/lib/queries'
import type { Organization, Wallet } from '@/lib/types'

/**
 * One wallet: its ledger balance, what holds set aside of it and what is available, its movements in a period
 * for those who see entries, its holder and its ledger account, with links to the account's entries and holds
 * and, for those who may, a new hold. A merchant's wallet also shows its pricing and its withholding summary to
 * those who see pricing. A wallet in COP shows the bank accounts it is paid out to and, for those who may,
 * requesting a payout.
 */
export function WalletPage() {
  const { walletId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <WalletDetail key={`${active.id}/${walletId}`} organization={active} walletId={walletId} />
}

function WalletDetail({ organization, walletId }: { organization: Organization; walletId: string }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const wallet = useWallet(organization.id, walletId)
  const chart = useAccounts(organization.id)
  const canManage = organization.permissions.includes('wallets.manage')
  const canHold = organization.permissions.includes('holds.manage')
  const [holding, setHolding] = useState(false)

  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) })
  const close = useMutation({
    mutationFn: () => api<Wallet>(`/wallets/${walletId}/close`, { method: 'POST', organizationId: organization.id }),
    onSettled: refresh,
  })
  const reopen = useMutation({
    mutationFn: () => api<Wallet>(`/wallets/${walletId}/reopen`, { method: 'POST', organizationId: organization.id }),
    onSettled: refresh,
  })
  const error = close.error ?? reopen.error

  const back = (
    <Link to="/wallets" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('wallet.back')}
    </Link>
  )

  if (wallet.isPending) {
    return <LoadingState />
  }
  if (wallet.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={wallet} />
      </div>
    )
  }

  const { holder, account } = wallet.data
  const group = chart.data?.items.find((candidate) => candidate.id === account.parentId)
  const showsPricing = holder.kind === 'merchant' && organization.permissions.includes('pricing.view')

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={holder.name}
          description={t('wallet.subtitle', { kind: t(`holderKinds.${holder.kind}`), currency: wallet.data.currency })}
        />
        <div className="flex flex-wrap items-center gap-3">
          <StatusBadge status={wallet.data.status} />
          {canHold && wallet.data.status === 'active' && !holding && (
            <Button variant="secondary" onClick={() => setHolding(true)}>
              <Lock className="size-4" aria-hidden />
              {t('wallet.placeHold')}
            </Button>
          )}
          {canManage &&
            (wallet.data.status === 'active' ? (
              <Button
                variant="secondary"
                disabled={close.isPending}
                onClick={handler(async () => {
                  if (await confirm(t('wallet.closeConfirm', { name: holder.name }))) {
                    close.mutate()
                  }
                })}
              >
                {t('wallet.close')}
              </Button>
            ) : (
              <Button variant="secondary" disabled={reopen.isPending} onClick={() => reopen.mutate()}>
                {t('wallet.reopen')}
              </Button>
            ))}
        </div>
      </div>
      {error !== null && (
        <div className="mt-4">
          <ErrorState error={error} />
        </div>
      )}
      {holding && (
        <div className="mt-8">
          <NewHoldForm
            organization={organization}
            account={{
              id: account.id,
              code: account.code,
              name: holder.name,
              currency: wallet.data.currency,
              wallet: true,
            }}
            onCancel={() => setHolding(false)}
          />
        </div>
      )}
      {account.balance !== null && (
        <Card className="mt-8">
          <CardHeader title={t('wallet.balance')} description={t('wallet.balanceHint')} />
          <CardBody className="flex flex-wrap items-end justify-between gap-6">
            <div className="flex flex-wrap gap-x-10 gap-y-3">
              <div>
                <div className="text-xs text-neutral-500">{t('balances.ledger')}</div>
                <Money
                  organizationId={organization.id}
                  amount={account.balance.balance}
                  currency={wallet.data.currency}
                  className="text-xl font-semibold"
                />
              </div>
              <div>
                <div className="text-xs text-neutral-500">{t('balances.held')}</div>
                <Money
                  organizationId={organization.id}
                  amount={account.balance.held}
                  currency={wallet.data.currency}
                  className="text-xl font-semibold"
                />
              </div>
              <div>
                <div className="text-xs text-neutral-500">{t('balances.available')}</div>
                <Money
                  organizationId={organization.id}
                  amount={account.balance.available}
                  currency={wallet.data.currency}
                  className="text-xl font-semibold"
                />
              </div>
              <div>
                <div className="text-xs text-neutral-500">{t('wallet.credits')}</div>
                <Money
                  organizationId={organization.id}
                  amount={account.balance.credits}
                  currency={wallet.data.currency}
                />
              </div>
              <div>
                <div className="text-xs text-neutral-500">{t('wallet.debits')}</div>
                <Money
                  organizationId={organization.id}
                  amount={account.balance.debits}
                  currency={wallet.data.currency}
                />
              </div>
            </div>
            <div className="flex flex-col items-end gap-1">
              <Link
                to={`/entries?accountId=${account.id}`}
                className="text-sm font-medium text-accent-700 hover:underline"
              >
                {t('wallet.entries')}
              </Link>
              {organization.permissions.includes('holds.view') && (
                <Link
                  to={`/holds?accountId=${account.id}`}
                  className="text-sm font-medium text-accent-700 hover:underline"
                >
                  {t('wallet.holds')}
                </Link>
              )}
              {organization.permissions.includes('payments.view') && (
                <Link
                  to={`/payments?walletId=${wallet.data.id}`}
                  className="text-sm font-medium text-accent-700 hover:underline"
                >
                  {t('wallet.payments')}
                </Link>
              )}
              {organization.permissions.includes('payouts.view') && (
                <Link
                  to={`/payouts?walletId=${wallet.data.id}`}
                  className="text-sm font-medium text-accent-700 hover:underline"
                >
                  {t('wallet.payouts')}
                </Link>
              )}
            </div>
          </CardBody>
        </Card>
      )}
      {organization.permissions.includes('entries.view') && (
        <div className="mt-6">
          <AccountMovementsCard organization={organization} accountId={account.id} currency={wallet.data.currency} />
        </div>
      )}
      {organization.permissions.includes('reports.view') && (
        <div className="mt-6">
          <AccountStatementCard
            organization={organization}
            subject={{ walletId: wallet.data.id }}
            currency={wallet.data.currency}
          />
        </div>
      )}
      {organization.permissions.includes('reports.view') && holder.kind === 'merchant' && (
        <div className="mt-6">
          <MerchantSettlementCard
            organization={organization}
            walletId={wallet.data.id}
            currency={wallet.data.currency}
          />
        </div>
      )}
      <div className="mt-6 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('wallet.holder')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('wallet.holderKind'), value: t(`holderKinds.${holder.kind}`) },
                { label: t('wallet.holderName'), value: holder.name },
                {
                  label: t('wallet.externalReference'),
                  value: <span className="font-mono text-xs">{holder.externalReference}</span>,
                },
              ]}
            />
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('wallet.account')} description={t('wallet.accountHint')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('wallet.code'), value: <span className="font-mono text-xs">{account.code}</span> },
                { label: t('wallet.accountName'), value: account.name },
                { label: t('wallet.type'), value: t(`accountTypes.${account.type}`) },
                { label: t('wallet.normalSide'), value: t(`normalSides.${account.normalSide}`) },
                { label: t('wallet.constraint'), value: t(`balanceConstraints.${account.balanceConstraint}`) },
                {
                  label: t('wallet.group'),
                  value:
                    group === undefined
                      ? ''
                      : t('common.codeAndName', { code: group.code, name: accountName(t, group) }),
                },
                { label: t('wallet.status'), value: <StatusBadge status={account.status} /> },
              ]}
            />
            <p className="mt-4 flex flex-wrap gap-x-4 text-xs text-neutral-500">
              <span>{t('wallet.createdAt', { date: formatDate(wallet.data.createdAt, i18n.language) })}</span>
              {wallet.data.closedAt !== null && (
                <span>{t('wallet.closedAt', { date: formatDate(wallet.data.closedAt, i18n.language) })}</span>
              )}
            </p>
          </CardBody>
        </Card>
      </div>
      <div className="mt-6 grid gap-6 md:grid-cols-2">
        <WalletDocumentCard organization={organization} wallet={wallet.data} />
        {organization.permissions.includes('keys.view') && (
          <WalletKeysCard organization={organization} wallet={wallet.data} />
        )}
      </div>
      {organization.permissions.includes('keys.manage') && wallet.data.currency === 'COP' && (
        <div className="mt-6">
          <WalletQrCard organization={organization} wallet={wallet.data} />
        </div>
      )}
      {organization.permissions.includes('payouts.view') && wallet.data.currency === 'COP' && (
        <div className="mt-6 grid gap-6 md:grid-cols-2">
          <WalletDestinationsCard organization={organization} wallet={wallet.data} />
          {organization.permissions.includes('payouts.request') && wallet.data.status === 'active' && (
            <RequestPayoutCard organization={organization} wallet={wallet.data} />
          )}
        </div>
      )}
      {showsPricing && (
        <div className="mt-6 flex flex-col gap-6">
          <MerchantPricingCard organization={organization} wallet={wallet.data} />
          <WithholdingSummaryCard organization={organization} wallet={wallet.data} />
        </div>
      )}
    </div>
  )
}
