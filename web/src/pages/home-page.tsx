import { CheckCircle2, CircleAlert, XCircle } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { BarChart, type Bar } from '@/components/bar-chart'
import { DateTime } from '@/components/date-time'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, ForbiddenState, LoadingState } from '@/components/ui/states'
import { cn } from '@/lib/cn'
import { formatMoney, minorUnitsOf } from '@/lib/money'
import { useActivity, useAttention, useBalance, useCurrencies } from '@/lib/queries'
import type {
  Activity,
  ActivityBucket,
  AttentionItem,
  CurrencyPosition,
  OrganizationActivity,
  Organization,
  PositionLine,
} from '@/lib/types'

/**
 * The organization's dashboard (ADR 117): what asks for attention; the position by purpose of the chart, the accounting
 * equation and the customer-funds indicator, from the ledger; and the activity of today and the last seven and thirty
 * days, from the movements projection, with its series. A management view made with the example chart, by currency
 * (COP and USD are never added together); most figures link to the screen that shows them.
 */
export function HomePage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Dashboard key={active.id} organization={active} />
}

function Dashboard({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const allowed = organization.permissions.includes('dashboard.view')
  const balance = useBalance(organization.id, allowed)
  const activity = useActivity(organization.id, allowed)
  const attention = useAttention(organization.id, allowed)
  const currencies = balance.data?.currencies.map((currency) => currency.currency) ?? []
  const [chosen, setChosen] = useState<string>('COP')
  const currency = currencies.includes(chosen) ? chosen : (currencies[0] ?? chosen)
  const position = balance.data?.currencies.find((candidate) => candidate.currency === currency)

  return (
    <div className="flex flex-col gap-8">
      <PageHeader title={t('dashboard.title')} description={organization.name} />
      {!allowed ? (
        <ForbiddenState />
      ) : (
        <>
          <p className="max-w-prose text-sm text-neutral-600">{t('dashboard.management')}</p>
          <AttentionCard organization={organization} query={attention} />
          {currencies.length > 1 && (
            <fieldset className="flex flex-wrap items-center gap-2">
              <legend className="sr-only">{t('dashboard.currency')}</legend>
              <span aria-hidden className="text-sm text-neutral-700">
                {t('dashboard.currency')}
              </span>
              {currencies.map((code) => (
                <label
                  key={code}
                  className={cn(
                    'cursor-pointer rounded-md border px-3 py-1.5 text-sm focus-within:outline-2 focus-within:outline-accent-600',
                    code === currency
                      ? 'border-accent-600 bg-accent-50 font-medium text-accent-700'
                      : 'border-neutral-300 bg-white',
                  )}
                >
                  <input
                    type="radio"
                    name="dashboard-currency"
                    value={code}
                    checked={code === currency}
                    onChange={() => setChosen(code)}
                    className="sr-only"
                  />
                  {code}
                </label>
              ))}
            </fieldset>
          )}
          <section aria-labelledby="dashboard-balance" className="flex flex-col gap-4">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h2 id="dashboard-balance" className="text-lg font-semibold text-neutral-900">
                {t('dashboard.balance.title', { currency })}
              </h2>
              {balance.data !== undefined && (
                <p className="text-xs text-neutral-600">
                  {t('dashboard.balance.asOf')} <DateTime value={balance.data.asOf} />
                </p>
              )}
            </div>
            {balance.isPending && <LoadingState />}
            {balance.isError && <ErrorState of={balance} />}
            {position !== undefined && <PositionView organization={organization} position={position} />}
          </section>
          <ActivitySection organization={organization} query={activity} currency={currency} />
        </>
      )}
    </div>
  )
}

/** What asks for attention, each item with its link; only what the role may see came from the API. */
function AttentionCard({
  organization,
  query,
}: {
  organization: Organization
  query: ReturnType<typeof useAttention>
}) {
  const { t } = useTranslation()
  const items = query.data?.items.filter((item) => item.count > 0) ?? []
  return (
    <Card>
      <CardHeader title={t('dashboard.attention.title')} description={t('dashboard.attention.hint')} />
      <CardBody>
        {query.isPending && <LoadingState />}
        {query.isError && <ErrorState of={query} />}
        {query.isSuccess && items.length === 0 && <EmptyState>{t('dashboard.attention.none')}</EmptyState>}
        {items.length > 0 && (
          <ul className="flex flex-col divide-y divide-neutral-100">
            {items.map((item) => (
              <li key={item.kind} className="flex flex-wrap items-start justify-between gap-3 py-2.5">
                <div className="flex min-w-0 items-start gap-2">
                  <CircleAlert className="mt-0.5 size-4 shrink-0 text-amber-700" aria-hidden />
                  <div className="min-w-0">
                    <Link to={attentionLink(item)} className="text-sm font-medium text-accent-700 hover:underline">
                      {t(`dashboard.attention.kinds.${item.kind}`, { count: item.count })}
                    </Link>
                    {item.canApprove !== null && (
                      <p className="text-xs text-neutral-600">
                        {t('dashboard.attention.canApprove', { count: item.canApprove })}
                      </p>
                    )}
                    {item.since !== null && (
                      <p className="text-xs text-neutral-600">
                        {t(
                          item.kind === 'tokens_expiring' ? 'dashboard.attention.soonest' : 'dashboard.attention.since',
                        )}{' '}
                        <DateTime value={item.since} />
                      </p>
                    )}
                  </div>
                </div>
              </li>
            ))}
          </ul>
        )}
        {query.isSuccess && organization.permissions.includes('reconciliation.view') && (
          <p className="mt-3 text-xs text-neutral-600">{t('dashboard.attention.reconciliationNote')}</p>
        )}
      </CardBody>
    </Card>
  )
}

function attentionLink(item: AttentionItem): string {
  switch (item.kind) {
    case 'differences_open':
      return '/reconciliation'
    case 'adjustments_pending':
      return '/reconciliation'
    case 'payouts_late':
      return '/payouts'
    case 'webhook_destinations_disabled':
    case 'webhook_deliveries_failed':
      return '/webhooks'
    case 'invariants_failing':
      return '/health'
    case 'entries_waiting_for_seal':
      return '/seals'
    case 'tokens_expiring':
      return '/tokens'
  }
}

/** Where a line of the position is shown: its one account, or the chart's group of wallets. */
function positionLink(line: PositionLine): string {
  if (line.accountIds.length === 1) {
    return `/accounts/${line.accountIds[0] ?? ''}`
  }
  return '/accounts'
}

function PositionView({ organization, position }: { organization: Organization; position: CurrencyPosition }) {
  const { t } = useTranslation()
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency={position.currency} className={className} />
  )
  const { equation, customerFunds: funds } = position
  return (
    <div className="flex flex-col gap-6">
      <Card>
        <CardHeader title={t('dashboard.position.title')} description={t('dashboard.position.hint')} />
        <CardBody>
          <ul className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,15rem),1fr))] gap-4">
            {position.position.map((line) => (
              <li key={line.purpose} className="min-w-0 rounded-md border border-neutral-200 p-3">
                <Link to={positionLink(line)} className="text-sm font-medium text-accent-700 hover:underline">
                  {t(`dashboard.position.purposes.${line.purpose}`)}
                </Link>
                <div className="mt-1">{money(line.balance, 'text-lg font-semibold')}</div>
                {line.held !== null && line.available !== null && (
                  <dl className="mt-1 grid grid-cols-[auto_minmax(0,1fr)] gap-x-3 text-xs text-neutral-600">
                    <dt>{t('balances.held')}</dt>
                    <dd className="text-right">{money(line.held)}</dd>
                    <dt>{t('balances.available')}</dt>
                    <dd className="text-right">{money(line.available)}</dd>
                  </dl>
                )}
              </li>
            ))}
          </ul>
        </CardBody>
      </Card>
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
        <Card>
          <CardHeader title={t('dashboard.equation.title')} description={t('dashboard.equation.hint')} />
          <CardBody className="flex flex-col gap-3">
            <dl className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-4 gap-y-1.5 text-sm">
              <dt>{t('dashboard.equation.assets')}</dt>
              <dd className="text-right">{money(equation.assets)}</dd>
              <dt>{t('dashboard.equation.liabilities')}</dt>
              <dd className="text-right">{money(equation.liabilities)}</dd>
              <dt>{t('dashboard.equation.equity')}</dt>
              <dd className="text-right">{money(equation.equity)}</dd>
              <dt>{t('dashboard.equation.income')}</dt>
              <dd className="text-right">{money(equation.income)}</dd>
              <dt>{t('dashboard.equation.expenses')}</dt>
              <dd className="text-right">{money(equation.expenses)}</dd>
            </dl>
            <Verdict holds={equation.holds}>
              {equation.holds ? t('dashboard.equation.holds') : t('dashboard.equation.fails')} {money(equation.left)}{' '}
              {equation.holds ? '=' : '≠'} {money(equation.right)}
            </Verdict>
            <Link to="/reports" className="text-sm text-accent-700 hover:underline">
              {t('dashboard.equation.open')}
            </Link>
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('dashboard.funds.title')} description={t('dashboard.funds.hint')} />
          <CardBody className="flex flex-col gap-3">
            <dl className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-4 gap-y-1.5 text-sm">
              <dt className="font-medium">{t('dashboard.funds.owed')}</dt>
              <dd className="text-right font-medium">{money(funds.owed)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.customer_wallets')}</dt>
              <dd className="text-right">{money(funds.customerWallets)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.merchant_wallets')}</dt>
              <dd className="text-right">{money(funds.merchantWallets)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.payouts_in_transit')}</dt>
              <dd className="text-right">{money(funds.payoutsInTransit)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.incoming_payments_to_return')}</dt>
              <dd className="text-right">{money(funds.incomingPaymentsToReturn)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.payouts_to_return')}</dt>
              <dd className="text-right">{money(funds.payoutsToReturn)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.unidentified_rail_funds')}</dt>
              <dd className="text-right">{money(funds.unidentifiedRailFunds)}</dd>
              <dt className="pt-2 font-medium">{t('dashboard.funds.available')}</dt>
              <dd className="pt-2 text-right font-medium">{money(funds.available)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.rail_clearing')}</dt>
              <dd className="text-right">{money(funds.railClearing)}</dd>
              <dt className="pl-3 text-neutral-700">{t('dashboard.position.purposes.payout_bank')}</dt>
              <dd className="text-right">{money(funds.payoutBank)}</dd>
              <dt className="border-t border-neutral-200 pt-2 font-medium">{t('dashboard.funds.difference')}</dt>
              <dd className="border-t border-neutral-200 pt-2 text-right font-semibold">{money(funds.difference)}</dd>
            </dl>
            <p className="text-xs text-neutral-600">{t('dashboard.funds.note')}</p>
          </CardBody>
        </Card>
      </div>
    </div>
  )
}

function Verdict({ holds, children }: { holds: boolean; children: ReactNode }) {
  return (
    <p
      role={holds ? 'status' : 'alert'}
      className={cn(
        'flex flex-wrap items-center gap-2 rounded-md border px-3 py-2 text-sm',
        holds ? 'border-emerald-200 bg-emerald-50 text-emerald-900' : 'border-red-200 bg-red-50 text-red-900',
      )}
    >
      {holds ? (
        <CheckCircle2 className="size-4 shrink-0" aria-hidden />
      ) : (
        <XCircle className="size-4 shrink-0" aria-hidden />
      )}
      {children}
    </p>
  )
}

const FIGURES = ['paymentsReceived', 'returns', 'refunds', 'payoutsRequested', 'payoutsPaid', 'fees'] as const

function ActivitySection({
  organization,
  query,
  currency,
}: {
  organization: Organization
  query: ReturnType<typeof useActivity>
  currency: string
}) {
  const { t } = useTranslation()
  const data = query.data
  return (
    <section aria-labelledby="dashboard-activity" className="flex flex-col gap-4">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="dashboard-activity" className="text-lg font-semibold text-neutral-900">
          {t('dashboard.activity.title', { currency })}
        </h2>
        {data !== undefined && (
          <p className="text-xs text-neutral-600">{t('dashboard.activity.timeZone', { zone: data.timeZone })}</p>
        )}
      </div>
      {query.isPending && <LoadingState />}
      {query.isError && <ErrorState of={query} />}
      {data !== undefined && (
        <>
          <Freshness organization={organization} activity={data} />
          <Card>
            <DataTable label={t('dashboard.activity.table')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-600">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('dashboard.activity.figure')}
                  </th>
                  {data.periods.map((period) => (
                    <th key={period.name} scope="col" className="py-2 pr-6 text-right font-medium">
                      {t(`dashboard.activity.periods.${period.name}`)}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {FIGURES.map((figure) => (
                  <tr key={figure}>
                    <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-normal">
                      {t(`dashboard.activity.figures.${figure}`)}
                    </th>
                    {data.periods.map((period) => {
                      const value = period.currencies[currency]?.[figure]
                      return (
                        <td key={period.name} className="py-2.5 pr-6 text-right">
                          <Link
                            to={activityLink(figure, period.from, period.to, data.timeZone)}
                            className="hover:underline"
                          >
                            <span className="block text-neutral-700">
                              {t('dashboard.activity.count', { count: value?.count ?? 0 })}
                            </span>
                            <Money organizationId={organization.id} amount={value?.amount ?? 0} currency={currency} />
                          </Link>
                        </td>
                      )
                    })}
                  </tr>
                ))}
                <tr>
                  <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-normal">
                    {t('dashboard.activity.feesUndone')}
                  </th>
                  {data.periods.map((period) => (
                    <td key={period.name} className="py-2.5 pr-6 text-right">
                      <Link to="/reports" className="hover:underline">
                        <Money
                          organizationId={organization.id}
                          amount={period.currencies[currency]?.feesUndone ?? 0}
                          currency={currency}
                        />
                      </Link>
                    </td>
                  ))}
                </tr>
                <tr>
                  <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-medium">
                    {t('dashboard.activity.result')}
                  </th>
                  {data.periods.map((period) => (
                    <td key={period.name} className="py-2.5 pr-6 text-right font-medium">
                      <Link to="/reports" className="hover:underline">
                        <Money
                          organizationId={organization.id}
                          amount={period.currencies[currency]?.result ?? 0}
                          currency={currency}
                        />
                      </Link>
                    </td>
                  ))}
                </tr>
              </tbody>
            </DataTable>
          </Card>
          <p className="text-xs text-neutral-600">{t('dashboard.activity.resultNote')}</p>
          <div className="grid grid-cols-1 gap-6 xl:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
            <Card>
              <CardBody>
                <SeriesChart
                  organization={organization}
                  buckets={data.hourly}
                  currency={currency}
                  timeZone={data.timeZone}
                  hourly
                />
              </CardBody>
            </Card>
            <Card>
              <CardBody>
                <SeriesChart
                  organization={organization}
                  buckets={data.daily}
                  currency={currency}
                  timeZone={data.timeZone}
                  hourly={false}
                />
              </CardBody>
            </Card>
          </div>
        </>
      )}
    </section>
  )
}

/** Where the projection stands: the activity is as fresh as it is. */
function Freshness({ organization, activity }: { organization: Organization; activity: OrganizationActivity }) {
  const { t } = useTranslation()
  const behind = activity.projection.missingLines > 0
  return (
    <p className={cn('flex flex-wrap items-center gap-2 text-sm', behind ? 'text-amber-900' : 'text-neutral-600')}>
      {behind ? (
        <CircleAlert className="size-4 shrink-0" aria-hidden />
      ) : (
        <CheckCircle2 className="size-4 shrink-0 text-emerald-700" aria-hidden />
      )}
      {behind
        ? t('dashboard.activity.behind', { count: activity.projection.missingLines })
        : t('dashboard.activity.upToDate')}{' '}
      <DateTime value={activity.projection.upToDate} />
      {organization.permissions.includes('events.view') && (
        <Link to="/health" className="text-accent-700 hover:underline">
          {t('dashboard.activity.openHealth')}
        </Link>
      )}
    </p>
  )
}

/** The day in the time zone of the cutoffs, as YYYY-MM-DD, for the lists' filters. */
function dayIn(instant: string, timeZone: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(
    new Date(instant),
  )
}

function activityLink(figure: (typeof FIGURES)[number], from: string, to: string, timeZone: string): string {
  const days = `from=${dayIn(from, timeZone)}&to=${dayIn(to, timeZone)}`
  switch (figure) {
    case 'paymentsReceived':
      return `/entries?kind=incoming_payment&${days}`
    case 'payoutsRequested':
      return `/entries?kind=payout_request&${days}`
    case 'payoutsPaid':
      return `/entries?kind=payout_settlement&${days}`
    case 'returns':
      return `/payments?status=returned&${days}`
    case 'refunds':
      return `/payments?${days}`
    case 'fees':
      return '/reports'
  }
}

function SeriesChart({
  organization,
  buckets,
  currency,
  timeZone,
  hourly,
}: {
  organization: Organization
  buckets: ActivityBucket[]
  currency: string
  timeZone: string
  hourly: boolean
}) {
  const { t, i18n } = useTranslation()
  const currencies = useCurrencies(organization.id)
  const minorUnits = minorUnitsOf(currencies.data?.items, currency)
  const label = new Intl.DateTimeFormat(
    i18n.language,
    hourly ? { timeZone, hour: '2-digit', minute: '2-digit' } : { timeZone, month: 'short', day: 'numeric' },
  )
  const bars: Bar[] = buckets.map((bucket) => {
    const activity: Activity | undefined = bucket.currencies[currency]
    const amount = activity?.paymentsReceived.amount ?? 0
    return {
      key: bucket.from,
      label: label.format(new Date(bucket.from)),
      value: amount,
      text: `${formatMoney(t, i18n.language, amount, currency, minorUnits)} · ${t('dashboard.activity.count', { count: activity?.paymentsReceived.count ?? 0 })}`,
    }
  })
  return (
    <BarChart
      title={hourly ? t('dashboard.activity.hourly') : t('dashboard.activity.daily')}
      bars={bars}
      emptyText={t('dashboard.activity.noHistory')}
      figuresText={t('dashboard.activity.seeFigures')}
    />
  )
}
