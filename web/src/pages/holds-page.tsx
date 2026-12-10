import { Plus, X } from 'lucide-react'
import { DateTime } from '@/components/date-time'
import { LoadMore } from '@/components/ui/load-more'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountPicker } from '@/components/account-picker'
import { HoldStatusBadge } from '@/components/hold-status-badge'
import { Money } from '@/components/money'
import { NewHoldForm } from '@/components/new-hold-form'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { accountName, lineAccountName } from '@/lib/accounts'
import { useAccount, useHolds, type HoldFilters } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import { HOLD_STATUSES, type HoldStatus, type Organization } from '@/lib/types'

export function HoldsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Holds key={active.id} organization={active} />
}

/** The filters live in the address, so that a wallet can link to its own holds. */
function useFilters(): [HoldFilters, (next: Partial<HoldFilters>) => void] {
  const [params, setParams] = useSearchParams()
  const filters = useMemo<HoldFilters>(() => {
    const status = params.get('status') ?? ''
    return {
      accountId: params.get('accountId') ?? '',
      status: (HOLD_STATUSES as readonly string[]).includes(status) ? (status as HoldStatus) : '',
    }
  }, [params])
  const update = (next: Partial<HoldFilters>) => {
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

function Holds({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const [filters, setFilters] = useFilters()
  const [creating, setCreating] = useState(false)
  const holds = useHolds(organization.id, filters)
  const filteredAccount = useAccount(organization.id, filters.accountId)
  const canManage = organization.permissions.includes('holds.manage')
  const items = holds.data?.pages.flatMap((page) => page.items) ?? []
  const filtered = filters.accountId !== '' || filters.status !== ''

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('holds.title')} description={t('holds.description')} />
        {canManage && !creating && (
          <Button onClick={() => setCreating(true)}>
            <Plus className="size-4" aria-hidden />
            {t('holds.new')}
          </Button>
        )}
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {creating && <NewHoldForm organization={organization} onCancel={() => setCreating(false)} />}
        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-72 flex-1">
            <Field label={t('holds.filters.account')} htmlFor="holdAccount">
              {filters.accountId === '' ? (
                <AccountPicker
                  organizationId={organization.id}
                  id="holdAccount"
                  label={t('holds.filters.account')}
                  value={null}
                  onChange={(account) => setFilters({ accountId: account?.id ?? '' })}
                  holdable
                />
              ) : (
                <div className="flex h-9 items-center justify-between gap-2 rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm">
                  <span id="holdAccount" className="min-w-0 truncate">
                    {filteredAccount.data === undefined ? (
                      <span className="font-mono text-xs">{filters.accountId}</span>
                    ) : (
                      t('common.codeAndName', {
                        code: filteredAccount.data.code,
                        name: accountName(t, filteredAccount.data),
                      })
                    )}
                  </span>
                  <button
                    type="button"
                    aria-label={t('holds.filters.clearAccount')}
                    className="rounded p-0.5 text-neutral-500 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
                    onClick={() => setFilters({ accountId: '' })}
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
              )}
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('holds.filters.status')} htmlFor="holdStatus">
              <Select
                id="holdStatus"
                value={filters.status}
                onChange={(event) => setFilters({ status: event.target.value as HoldStatus | '' })}
              >
                <option value="">{t('holds.filters.all')}</option>
                {HOLD_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {t(`holdStatuses.${status}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
        </div>
        {holds.isPending && <LoadingState />}
        {holds.isError && <ErrorState of={holds} />}
        {holds.isSuccess && items.length === 0 && (
          <EmptyState>{filtered ? t('holds.empty') : t('holds.emptyAll')}</EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('holds.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('holds.columns.createdAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('holds.columns.description')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('holds.columns.account')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('holds.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('holds.columns.amount')}
                  </th>
                  <th scope="col" className="py-2 pr-6 font-medium">
                    {t('holds.columns.expiresAt')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((hold) => (
                  <tr key={hold.id}>
                    <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                      <DateTime value={hold.createdAt} />
                    </td>
                    <td className="py-2.5 pr-4">
                      <Link to={`/holds/${hold.id}`} className="font-medium text-accent-700 hover:underline">
                        {systemText(t, hold.description)}
                      </Link>
                    </td>
                    <td className="py-2.5 pr-4">
                      <span className="mr-1.5 font-mono text-xs">{hold.account.code}</span>
                      {lineAccountName(t, hold.account)}
                    </td>
                    <td className="py-2.5 pr-4">
                      <HoldStatusBadge status={hold.status} />
                    </td>
                    <td className="py-2.5 pr-4 text-right">
                      <Money organizationId={organization.id} amount={hold.amount} currency={hold.currency} />
                    </td>
                    <td className="py-2.5 pr-6 whitespace-nowrap text-neutral-600">
                      <DateTime value={hold.expiresAt} />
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
              hasNextPage={holds.hasNextPage}
              isFetchingNextPage={holds.isFetchingNextPage}
              fetchNextPage={holds.fetchNextPage}
              shown={items.length}
            />
          </div>
        )}
      </div>
    </div>
  )
}
