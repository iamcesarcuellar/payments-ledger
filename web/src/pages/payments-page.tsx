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
import { PaymentStatusBadge } from '@/components/payment-status-badge'
import { Card } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { keyTypeName } from '@/lib/payments'
import { usePayments, useWallet, type PaymentFilters } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import { PAYMENT_STATUSES, type Organization, type PaymentStatus } from '@/lib/types'

/** Incoming payments of the organization, newest first: what the instant-payment rail delivered and how it ended. */
export function PaymentsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Payments key={active.id} organization={active} />
}

/** The filters live in the address, so that a wallet can link to its own payments. */
function useFilters(): [PaymentFilters, (next: Partial<PaymentFilters>) => void] {
  const [params, setParams] = useSearchParams()
  const filters = useMemo<PaymentFilters>(() => {
    const status = params.get('status') ?? ''
    return {
      status: (PAYMENT_STATUSES as readonly string[]).includes(status) ? (status as PaymentStatus) : '',
      walletId: params.get('walletId') ?? '',
      from: params.get('from') ?? '',
      to: params.get('to') ?? '',
    }
  }, [params])
  const update = (next: Partial<PaymentFilters>) => {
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

function Payments({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const [filters, setFilters] = useFilters()
  const payments = usePayments(organization.id, filters)
  const wallet = useWallet(organization.id, filters.walletId)
  const items = payments.data?.pages.flatMap((page) => page.items) ?? []
  const filtered = filters.status !== '' || filters.walletId !== '' || filters.from !== '' || filters.to !== ''

  return (
    <div>
      <PageHeader title={t('payments.title')} description={t('payments.description')} />
      <div className="mt-8 flex flex-col gap-6">
        <div className="flex flex-wrap items-end gap-3">
          {filters.walletId !== '' && (
            <div className="min-w-64 flex-1">
              <Field label={t('payments.filters.wallet')} htmlFor="paymentWallet">
                <div className="flex h-9 items-center justify-between gap-2 rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm">
                  <span id="paymentWallet" className="min-w-0 truncate">
                    {wallet.data === undefined ? (
                      <span className="font-mono text-xs">{filters.walletId}</span>
                    ) : (
                      wallet.data.holder.name
                    )}
                  </span>
                  <button
                    type="button"
                    aria-label={t('payments.filters.clearWallet')}
                    className="rounded p-0.5 text-neutral-500 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
                    onClick={() => setFilters({ walletId: '' })}
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
              </Field>
            </div>
          )}
          <div className="w-44">
            <Field label={t('payments.filters.status')} htmlFor="paymentStatus">
              <Select
                id="paymentStatus"
                value={filters.status}
                onChange={(event) => setFilters({ status: event.target.value as PaymentStatus | '' })}
              >
                <option value="">{t('payments.filters.all')}</option>
                {PAYMENT_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {t(`paymentStatuses.${status}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('payments.filters.from')} htmlFor="paymentFrom">
              <Input
                id="paymentFrom"
                type="date"
                value={filters.from}
                onChange={(event) => setFilters({ from: event.target.value })}
              />
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('payments.filters.to')} htmlFor="paymentTo">
              <Input
                id="paymentTo"
                type="date"
                value={filters.to}
                onChange={(event) => setFilters({ to: event.target.value })}
              />
            </Field>
          </div>
        </div>
        {payments.isPending && <LoadingState />}
        {payments.isError && <ErrorState of={payments} />}
        {payments.isSuccess && items.length === 0 && (
          <EmptyState>{filtered ? t('payments.empty') : t('payments.emptyAll')}</EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('payments.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('payments.columns.receivedAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payments.columns.payer')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payments.columns.wallet')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('payments.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-6 text-right font-medium">
                    {t('payments.columns.amount')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((payment) => (
                  <tr key={payment.id}>
                    <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                      <DateTime value={payment.receivedAt} />
                    </td>
                    <td className="py-2.5 pr-4">
                      <Link to={`/payments/${payment.id}`} className="font-medium text-accent-700 hover:underline">
                        {payment.payer.name === '' ? t('payments.unnamedPayer') : systemText(t, payment.payer.name)}
                      </Link>
                      <div className="text-xs text-neutral-500">
                        {t('payments.byKey', { type: keyTypeName(t, payment.key.type), value: payment.key.value })}
                      </div>
                    </td>
                    <td className="py-2.5 pr-4">
                      {payment.wallet === null ? (
                        <span className="text-neutral-500">{t('payments.noWallet')}</span>
                      ) : (
                        <Link to={`/wallets/${payment.wallet.id}`} className="hover:underline">
                          {payment.wallet.holderName ?? payment.wallet.id}
                        </Link>
                      )}
                    </td>
                    <td className="py-2.5 pr-4">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <PaymentStatusBadge status={payment.status} />
                        {payment.reason !== null && (
                          <span className="text-xs text-neutral-500">{t(`paymentReasons.${payment.reason}`)}</span>
                        )}
                      </div>
                    </td>
                    <td className="py-2.5 pr-6 text-right">
                      {payment.amount === null ? (
                        <span className="text-neutral-500">{t('payments.unreadableAmount')}</span>
                      ) : (
                        <Money organizationId={organization.id} amount={payment.amount} currency={payment.currency} />
                      )}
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
              hasNextPage={payments.hasNextPage}
              isFetchingNextPage={payments.isFetchingNextPage}
              fetchNextPage={payments.fetchNextPage}
              shown={items.length}
            />
          </div>
        )}
      </div>
    </div>
  )
}
