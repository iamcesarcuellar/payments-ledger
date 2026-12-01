import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { LoadMore } from '@/components/ui/load-more'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { Plus } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { StatusBadge } from '@/components/status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { ApiError, api } from '@/lib/api'
import { useIdempotencyKey } from '@/lib/idempotency'
import { problemMessage } from '@/lib/problems'
import { queryKeys, useCurrencies, useWallets, type WalletFilters } from '@/lib/queries'
import {
  ACCOUNT_STATUSES,
  HOLDER_KINDS,
  type AccountStatus,
  type Currency,
  type HolderKind,
  type Organization,
  type Wallet,
} from '@/lib/types'

const SEARCH_DELAY_MS = 300

export function WalletsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Wallets key={active.id} organization={active} />
}

function Wallets({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const [search, setSearch] = useState('')
  const [filters, setFilters] = useState<WalletFilters>({ q: '', holderKind: '', currency: '', status: '' })
  const [creating, setCreating] = useState(false)
  const wallets = useWallets(organization.id, filters)
  const currencies = useCurrencies(organization.id)
  const canManage = organization.permissions.includes('wallets.manage')
  const items = wallets.data?.pages.flatMap((page) => page.items) ?? []
  const filtered = filters.q !== '' || filters.holderKind !== '' || filters.currency !== '' || filters.status !== ''

  // The list follows the search box once typing pauses, not on every key.
  useEffect(() => {
    const timer = window.setTimeout(
      () => setFilters((current) => (current.q === search ? current : { ...current, q: search })),
      SEARCH_DELAY_MS,
    )
    return () => window.clearTimeout(timer)
  }, [search])

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('wallets.title')} description={t('wallets.description')} />
        {canManage && !creating && (
          <Button onClick={() => setCreating(true)}>
            <Plus className="size-4" aria-hidden />
            {t('wallets.new')}
          </Button>
        )}
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {creating && (
          <NewWalletForm
            organization={organization}
            currencies={currencies.data?.items ?? []}
            onCancel={() => setCreating(false)}
          />
        )}
        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-64 flex-1">
            <Field label={t('wallets.search')} htmlFor="walletSearch">
              <Input
                id="walletSearch"
                type="search"
                maxLength={100}
                placeholder={t('wallets.searchPlaceholder')}
                value={search}
                onChange={(event) => setSearch(event.target.value)}
              />
            </Field>
          </div>
          <div className="w-40">
            <Field label={t('wallets.filters.holderKind')} htmlFor="walletHolderKind">
              <Select
                id="walletHolderKind"
                value={filters.holderKind}
                onChange={(event) => setFilters({ ...filters, holderKind: event.target.value as HolderKind | '' })}
              >
                <option value="">{t('wallets.filters.all')}</option>
                {HOLDER_KINDS.map((kind) => (
                  <option key={kind} value={kind}>
                    {t(`holderKinds.${kind}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <div className="w-40">
            <Field label={t('wallets.filters.currency')} htmlFor="walletCurrency">
              <Select
                id="walletCurrency"
                value={filters.currency}
                onChange={(event) => setFilters({ ...filters, currency: event.target.value })}
              >
                <option value="">{t('wallets.filters.all')}</option>
                {(currencies.data?.items ?? []).map((currency) => (
                  <option key={currency.code} value={currency.code}>
                    {currency.code}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <div className="w-40">
            <Field label={t('wallets.filters.status')} htmlFor="walletStatus">
              <Select
                id="walletStatus"
                value={filters.status}
                onChange={(event) => setFilters({ ...filters, status: event.target.value as AccountStatus | '' })}
              >
                <option value="">{t('wallets.filters.all')}</option>
                {ACCOUNT_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {t(`accountStatuses.${status}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
        </div>
        {wallets.isPending && <LoadingState />}
        {wallets.isError && <ErrorState of={wallets} />}
        {wallets.isSuccess && items.length === 0 && (
          <EmptyState>{filtered ? t('wallets.empty') : t('wallets.emptyAll')}</EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('wallets.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('wallets.columns.holder')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('wallets.columns.holderKind')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('wallets.columns.account')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('wallets.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('balances.ledger')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('balances.held')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('balances.available')}
                  </th>
                  <th scope="col" className="py-2 pr-6 font-medium">
                    {t('wallets.columns.createdAt')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((wallet) => (
                  <tr key={wallet.id}>
                    <td className="py-2.5 pr-4 pl-6">
                      <Link to={`/wallets/${wallet.id}`} className="font-medium text-accent-700 hover:underline">
                        {wallet.holder.name}
                      </Link>
                      <div className="text-xs text-neutral-500">{wallet.holder.externalReference}</div>
                    </td>
                    <td className="py-2.5 pr-4">{t(`holderKinds.${wallet.holder.kind}`)}</td>
                    <td className="py-2.5 pr-4 font-mono text-xs">{wallet.account.code}</td>
                    <td className="py-2.5 pr-4">
                      <StatusBadge status={wallet.status} />
                    </td>
                    <td className="py-2.5 pr-4 text-right">
                      {wallet.account.balance !== null && (
                        <Money
                          organizationId={organization.id}
                          amount={wallet.account.balance.balance}
                          currency={wallet.currency}
                        />
                      )}
                    </td>
                    <td className="py-2.5 pr-4 text-right text-neutral-600">
                      {wallet.account.balance !== null && (
                        <Money
                          organizationId={organization.id}
                          amount={wallet.account.balance.held}
                          currency={wallet.currency}
                        />
                      )}
                    </td>
                    <td className="py-2.5 pr-4 text-right font-medium">
                      {wallet.account.balance !== null && (
                        <Money
                          organizationId={organization.id}
                          amount={wallet.account.balance.available}
                          currency={wallet.currency}
                        />
                      )}
                    </td>
                    <td className="py-2.5 pr-6 whitespace-nowrap text-neutral-600">
                      <DateTime value={wallet.createdAt} date />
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
              hasNextPage={wallets.hasNextPage}
              isFetchingNextPage={wallets.isFetchingNextPage}
              fetchNextPage={wallets.fetchNextPage}
              shown={items.length}
            />
          </div>
        )}
      </div>
    </div>
  )
}

interface CreateWalletBody {
  holder: { kind: HolderKind; name: string; externalReference: string }
  currency: string
}

function NewWalletForm({
  organization,
  currencies,
  onCancel,
}: {
  organization: Organization
  currencies: Currency[]
  onCancel: () => void
}) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [kind, setKind] = useState<HolderKind>('customer')
  const [name, setName] = useState('')
  const [externalReference, setExternalReference] = useState('')
  const [currency, setCurrency] = useState('COP')
  const idempotency = useIdempotencyKey()

  const create = useMutation({
    mutationFn: (body: CreateWalletBody) =>
      api<Wallet>('/wallets', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor(body),
      }),
    onSuccess: async (wallet) => {
      idempotency.renew()
      await queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) })
      void navigate(`/wallets/${wallet.id}`)
    },
  })
  const existing =
    create.error instanceof ApiError &&
    create.error.code === 'wallet-already-exists' &&
    typeof create.error.problem.walletId === 'string'
      ? create.error.problem.walletId
      : undefined

  return (
    <Card>
      <CardHeader title={t('wallets.form.title')} description={t('wallets.form.hint')} />
      <CardBody>
        <form
          className="flex flex-col gap-4"
          onSubmit={(event) => {
            event.preventDefault()
            create.mutate({ holder: { kind, name, externalReference }, currency })
          }}
        >
          <div className="grid gap-4 md:grid-cols-2">
            <Field label={t('wallets.form.holderKind')} htmlFor="newWalletKind">
              <Select id="newWalletKind" value={kind} onChange={(event) => setKind(event.target.value as HolderKind)}>
                {HOLDER_KINDS.map((option) => (
                  <option key={option} value={option}>
                    {t(`holderKinds.${option}`)}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label={t('wallets.form.currency')} htmlFor="newWalletCurrency">
              <Select id="newWalletCurrency" value={currency} onChange={(event) => setCurrency(event.target.value)}>
                {currencies.map((option) => (
                  <option key={option.code} value={option.code}>
                    {t('common.codeAndName', {
                      code: option.code,
                      name: t(`currencies.${option.code}`, { defaultValue: option.code }),
                    })}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label={t('wallets.form.holderName')} htmlFor="newWalletName">
              <Input
                id="newWalletName"
                required
                maxLength={120}
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            <Field label={t('wallets.form.externalReference')} htmlFor="newWalletReference">
              <Input
                id="newWalletReference"
                required
                maxLength={64}
                value={externalReference}
                onChange={(event) => setExternalReference(event.target.value)}
              />
            </Field>
          </div>
          {create.isError && (
            <Alert tone="error">
              {problemMessage(t, create.error)}
              {existing !== undefined && (
                <Link to={`/wallets/${existing}`} className="ml-2 font-medium underline">
                  {t('wallets.form.existing')}
                </Link>
              )}
            </Alert>
          )}
          <div className="flex items-center gap-3">
            <Button type="submit" disabled={create.isPending}>
              {create.isPending ? t('wallets.form.submitting') : t('wallets.form.submit')}
            </Button>
            <Button variant="ghost" onClick={onCancel}>
              {t('common.cancel')}
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}
