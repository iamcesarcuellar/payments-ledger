import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { StatusBadge } from '@/components/status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { accountName } from '@/lib/accounts'
import { api } from '@/lib/api'
import { formatDate } from '@/lib/format'
import { problemMessage } from '@/lib/problems'
import { queryKeys, useAccounts, useWallet } from '@/lib/queries'
import type { Organization, Wallet } from '@/lib/types'

/** One wallet: its holder and its ledger account. Balances arrive with journal entries. */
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
  const queryClient = useQueryClient()
  const wallet = useWallet(organization.id, walletId)
  const chart = useAccounts(organization.id)
  const canManage = organization.permissions.includes('wallets.manage')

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
    return <p className="text-sm text-neutral-500">{t('app.loading')}</p>
  }
  if (wallet.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert tone="error">{problemMessage(t, wallet.error)}</Alert>
      </div>
    )
  }

  const { holder, account } = wallet.data
  const group = chart.data?.items.find((candidate) => candidate.id === account.parentId)

  return (
    <div>
      {back}
      <div className="mt-4 flex items-start justify-between gap-4">
        <PageHeader
          title={holder.name}
          description={t('wallet.subtitle', { kind: t(`holderKinds.${holder.kind}`), currency: wallet.data.currency })}
        />
        <div className="flex items-center gap-3">
          <StatusBadge status={wallet.data.status} />
          {canManage &&
            (wallet.data.status === 'active' ? (
              <Button
                variant="secondary"
                disabled={close.isPending}
                onClick={() => {
                  if (window.confirm(t('wallet.closeConfirm', { name: holder.name }))) {
                    close.mutate()
                  }
                }}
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
          <Alert tone="error">{problemMessage(t, error)}</Alert>
        </div>
      )}
      <div className="mt-8 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('wallet.holder')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('wallet.holderKind'), value: t(`holderKinds.${holder.kind}`) },
                { label: t('wallet.holderName'), value: holder.name },
                { label: t('wallet.externalReference'), value: <span className="font-mono text-xs">{holder.externalReference}</span> },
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
                  value: group === undefined ? '' : t('common.codeAndName', { code: group.code, name: accountName(t, group) }),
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
    </div>
  )
}
