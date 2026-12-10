import { X } from 'lucide-react'
import { DateTime } from '@/components/date-time'
import { LoadMore } from '@/components/ui/load-more'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { CloseBatchNow, PayoutTabs } from '@/components/payout-section'
import { PayoutStatusBadge } from '@/components/payout-status-badge'
import { Card } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { destinationText } from '@/lib/payouts'
import { usePayouts, useWallet, type PayoutFilters } from '@/lib/queries'
import { PAYOUT_STATUSES, type Organization, type PayoutStatus } from '@/lib/types'

/** Payouts of the organization to bank accounts, newest first: their money left the wallet when they were requested. */
export function PayoutsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Payouts key={active.id} organization={active} />
}

/** The filters live in the address, so that a wallet and a batch can link to their own payouts. */
function useFilters(): [PayoutFilters, (next: Partial<PayoutFilters>) => void] {
  const [params, setParams] = useSearchParams()
  const filters = useMemo<PayoutFilters>(() => {
    const status = params.get('status') ?? ''
    return {
      status: (PAYOUT_STATUSES as readonly string[]).includes(status) ? (status as PayoutStatus) : '',
      walletId: params.get('walletId') ?? '',
      batchId: params.get('batchId') ?? '',
      from: params.get('from') ?? '',
      to: params.get('to') ?? '',
    }
  }, [params])
  const update = (next: Partial<PayoutFilters>) => {
    const merged = { ...filters, ...next }
    const search = new URLSearchParams()
    for (const [name, value] of Object.entries(merged)) {
      if (value !== '') search.set(name, value)
    }
    // A filter changes the list, not the screen: the page stays where it was.
    setParams(search, { replace: true, preventScrollReset: true })
  }
  return [filters, update]
}

function Payouts({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const [filters, setFilters] = useFilters()
  const payouts = usePayouts(organization.id, filters)
  const wallet = useWallet(organization.id, filters.walletId)
  const items = payouts.data?.pages.flatMap((page) => page.items) ?? []
  const filtered = Object.values(filters).some((value) => value !== '')

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('payouts.title')} description={t('payouts.description')} />
        <CloseBatchNow organization={organization} />
      </div>
      <div className="mt-6">
        <PayoutTabs />
      </div>
      <div className="mt-6 flex flex-col gap-6">
        <div className="flex flex-wrap items-end gap-3">
          {filters.walletId !== '' && (
            <div className="min-w-64 flex-1">
              <Field label={t('payouts.filters.wallet')} htmlFor="payoutWallet">
                <div className="flex h-9 items-center justify-between gap-2 rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm">
                  <span id="payoutWallet" className="min-w-0 truncate">
                    {wallet.data === undefined ? (
                      <span className="font-mono text-xs">{filters.walletId}</span>
                    ) : (
                      wallet.data.holder.name
                    )}
                  </span>
                  <button
                    type="button"
                    aria-label={t('payouts.filters.clearWallet')}
                    className="rounded p-0.5 text-neutral-500 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
                    onClick={() => setFilters({ walletId: '' })}
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
              </Field>
            </div>
          )}
          {filters.batchId !== '' && (
            <div className="min-w-56">
              <Field label={t('payouts.filters.batch')} htmlFor="payoutBatch">
                <div className="flex h-9 items-center justify-between gap-2 rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm">
                  <span id="payoutBatch" className="min-w-0 truncate font-mono text-xs">
                    {filters.batchId}
                  </span>
                  <button
                    type="button"
                    aria-label={t('payouts.filters.clearBatch')}
                    className="rounded p-0.5 text-neutral-500 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
                    onClick={() => setFilters({ batchId: '' })}
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
              </Field>
            </div>
          )}
          <div className="w-44">
            <Field label={t('payouts.filters.status')} htmlFor="payoutStatus">
              <Select
                id="payoutStatus"
                value={filters.status}
                onChange={(event) => setFilters({ status: event.target.value as PayoutStatus | '' })}
              >
                <option value="">{t('payouts.filters.all')}</option>
                {PAYOUT_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {t(`payoutStatuses.${status}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('payouts.filters.from')} htmlFor="payoutFrom">
              <Input
                id="payoutFrom"
                type="date"
                value={filters.from}
                onChange={(event) => setFilters({ from: event.target.value })}
              />
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('payouts.filters.to')} htmlFor="payoutTo">
              <Input
                id="payoutTo"
                type="date"
                value={filters.to}
                onChange={(event) => setFilters({ to: event.target.value })}
              />
            </Field>
          </div>
        </div>
        {payouts.isPending && <LoadingState />}
        {payouts.isError && <ErrorState of={payouts} />}
        {payouts.isSuccess && items.length === 0 && (
          <EmptyState>{filtered ? t('payouts.empty') : t('payouts.emptyAll')}</EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('payouts.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('payouts.columns.requestedAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payouts.columns.wallet')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payouts.columns.destination')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payouts.columns.batch')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payouts.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-6 text-right font-medium">
                    {t('payouts.columns.amount')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((payout) => (
                  <tr key={payout.id}>
                    <td className="py-2.5 pr-4 pl-6 whitespace-nowrap">
                      <Link to={`/payouts/${payout.id}`} className="font-medium text-accent-700 hover:underline">
                        <DateTime value={payout.requestedAt} />
                      </Link>
                    </td>
                    <td className="py-2.5 pr-4">
                      <Link to={`/wallets/${payout.wallet.id}`} className="hover:underline">
                        {payout.wallet.holderName ?? payout.wallet.id}
                      </Link>
                    </td>
                    <td className="py-2.5 pr-4 text-neutral-700">
                      {payout.destination === null ? '' : destinationText(t, payout.destination)}
                    </td>
                    <td className="py-2.5 pr-4">
                      {payout.batchId === null || payout.batchNumber === null ? (
                        <span className="text-neutral-500">{t('payouts.noBatch')}</span>
                      ) : (
                        <Link to={`/payouts/batches/${payout.batchId}`} className="hover:underline">
                          {t('payouts.batchNumber', { number: payout.batchNumber })}
                        </Link>
                      )}
                    </td>
                    <td className="py-2.5 pr-4">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <PayoutStatusBadge status={payout.status} />
                        {payout.reason !== null && (
                          <span className="text-xs text-neutral-500">{t(`bankReasons.${payout.reason}`)}</span>
                        )}
                      </div>
                    </td>
                    <td className="py-2.5 pr-6 text-right">
                      <Money organizationId={organization.id} amount={payout.amount} currency={payout.currency} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </DataTable>
          </Card>
        )}
        {items.length > 0 && (
          <div className="flex items-center gap-4">
            <LoadMore
              hasNextPage={payouts.hasNextPage}
              isFetchingNextPage={payouts.isFetchingNextPage}
              fetchNextPage={payouts.fetchNextPage}
              shown={items.length}
            />
          </div>
        )}
      </div>
    </div>
  )
}
