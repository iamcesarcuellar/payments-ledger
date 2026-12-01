import { ArrowLeft } from 'lucide-react'
import { Identifier } from '@/components/identifier'
import { DateTime } from '@/components/date-time'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountMovementsCard } from '@/components/account-movements'
import { AccountStatementCard } from '@/components/account-statement'
import { DetailList } from '@/components/detail-list'
import { HeldAndAvailable } from '@/components/held-and-available'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { StatusBadge } from '@/components/status-badge'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { accountName } from '@/lib/accounts'
import { useAccount, useAccounts } from '@/lib/queries'
import type { Organization } from '@/lib/types'

/**
 * One account of the chart: what it is, the group it sits in, its balance (or a group's totals) and, for a posting account
 * and those who see entries, its movements in a period with the balance each one left.
 */
export function AccountPage() {
  const { accountId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <AccountDetail key={`${active.id}/${accountId}`} organization={active} accountId={accountId} />
}

function AccountDetail({ organization, accountId }: { organization: Organization; accountId: string }) {
  const { t } = useTranslation()
  const account = useAccount(organization.id, accountId)
  const chart = useAccounts(organization.id)
  const canSeeEntries = organization.permissions.includes('entries.view')

  const back = (
    <Link to="/accounts" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('account.back')}
    </Link>
  )

  if (account.isPending) {
    return <LoadingState />
  }
  if (account.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={account} />
      </div>
    )
  }

  const data = account.data
  const name = accountName(t, data)
  const group =
    data.parentId === null ? undefined : chart.data?.items.find((candidate) => candidate.id === data.parentId)
  const takesHolds = data.kind === 'posting' && data.balanceConstraint === 'non_negative'
  const showsHolds = takesHolds && organization.permissions.includes('holds.view')

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={name}
          description={t('account.subtitle', { code: data.code, type: t(`accountTypes.${data.type}`) })}
        />
        <StatusBadge status={data.status} />
      </div>
      {data.balance !== null && data.currency !== null && (
        <Card className="mt-8">
          <CardHeader
            title={t('account.balance')}
            description={takesHolds ? t('account.balanceHintHeld') : t('account.balanceHint')}
          />
          <CardBody className="flex flex-wrap items-end justify-between gap-6">
            <div className="flex flex-wrap gap-x-10 gap-y-3">
              <div>
                <div className="text-xs text-neutral-500">{t('balances.ledger')}</div>
                <Money
                  organizationId={organization.id}
                  amount={data.balance.balance}
                  currency={data.currency}
                  className="text-xl font-semibold"
                />
              </div>
              {takesHolds && (
                <>
                  <div>
                    <div className="text-xs text-neutral-500">{t('balances.held')}</div>
                    <Money
                      organizationId={organization.id}
                      amount={data.balance.held}
                      currency={data.currency}
                      className="text-xl font-semibold"
                    />
                  </div>
                  <div>
                    <div className="text-xs text-neutral-500">{t('balances.available')}</div>
                    <Money
                      organizationId={organization.id}
                      amount={data.balance.available}
                      currency={data.currency}
                      className="text-xl font-semibold"
                    />
                  </div>
                </>
              )}
              <div>
                <div className="text-xs text-neutral-500">{t('account.debits')}</div>
                <Money organizationId={organization.id} amount={data.balance.debits} currency={data.currency} />
              </div>
              <div>
                <div className="text-xs text-neutral-500">{t('account.credits')}</div>
                <Money organizationId={organization.id} amount={data.balance.credits} currency={data.currency} />
              </div>
            </div>
            <div className="flex flex-col items-end gap-1">
              {canSeeEntries && (
                <Link
                  to={`/entries?accountId=${data.id}`}
                  className="text-sm font-medium text-accent-700 hover:underline"
                >
                  {t('account.entries')}
                </Link>
              )}
              {showsHolds && (
                <Link
                  to={`/holds?accountId=${data.id}`}
                  className="text-sm font-medium text-accent-700 hover:underline"
                >
                  {t('account.holds')}
                </Link>
              )}
            </div>
          </CardBody>
        </Card>
      )}
      {data.totals !== null && data.totals.length > 0 && (
        <Card className="mt-8">
          <CardHeader title={t('account.totals')} description={t('account.totalsHint')} />
          <CardBody>
            <ul className="divide-y divide-neutral-100 text-sm">
              {data.totals.map((total) => (
                <li key={total.currency} className="flex items-center justify-between gap-3 py-2">
                  <span>
                    {t('common.codeAndName', {
                      code: total.currency,
                      name: t(`currencies.${total.currency}`, { defaultValue: total.currency }),
                    })}
                  </span>
                  <span className="text-right">
                    <Money
                      organizationId={organization.id}
                      amount={total.balance}
                      currency={total.currency}
                      className="font-medium"
                    />
                    {total.held > 0 && (
                      <HeldAndAvailable
                        organizationId={organization.id}
                        held={total.held}
                        available={total.available}
                        currency={total.currency}
                      />
                    )}
                  </span>
                </li>
              ))}
            </ul>
          </CardBody>
        </Card>
      )}
      <Card className="mt-6">
        <CardHeader title={t('account.details')} />
        <CardBody>
          <DetailList
            items={[
              { label: t('account.code'), value: <Identifier value={data.code} /> },
              { label: t('account.name'), value: name },
              { label: t('account.type'), value: t(`accountTypes.${data.type}`) },
              { label: t('account.kind'), value: t(`accountKinds.${data.kind}`) },
              { label: t('account.normalSide'), value: t(`normalSides.${data.normalSide}`) },
              ...(data.currency === null
                ? []
                : [
                    {
                      label: t('account.currency'),
                      value: t('common.codeAndName', {
                        code: data.currency,
                        name: t(`currencies.${data.currency}`, { defaultValue: data.currency }),
                      }),
                    },
                  ]),
              ...(data.kind === 'posting'
                ? [{ label: t('account.constraint'), value: t(`balanceConstraints.${data.balanceConstraint}`) }]
                : []),
              ...(data.parentId === null
                ? []
                : [
                    {
                      label: t('account.group'),
                      value:
                        group === undefined
                          ? ''
                          : t('common.codeAndName', { code: group.code, name: accountName(t, group) }),
                    },
                  ]),
              { label: t('account.origin'), value: t(`accountOrigins.${data.origin}`) },
              { label: t('account.status'), value: <StatusBadge status={data.status} /> },
              { label: t('account.createdAt'), value: <DateTime value={data.createdAt} date /> },
              ...(data.closedAt === null
                ? []
                : [{ label: t('account.closedAt'), value: <DateTime value={data.closedAt} date /> }]),
              { label: t('account.identifier'), value: <Identifier value={data.id} /> },
            ]}
          />
        </CardBody>
      </Card>
      {data.kind === 'posting' && data.currency !== null && canSeeEntries && (
        <div className="mt-6">
          <AccountMovementsCard organization={organization} accountId={data.id} currency={data.currency} />
        </div>
      )}
      {data.kind === 'posting' && data.currency !== null && organization.permissions.includes('reports.view') && (
        <div className="mt-6">
          <AccountStatementCard organization={organization} subject={{ accountId: data.id }} currency={data.currency} />
        </div>
      )}
    </div>
  )
}
