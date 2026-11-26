import { Plus, X } from 'lucide-react'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountPicker } from '@/components/account-picker'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { accountName } from '@/lib/accounts'
import { formatDateTime } from '@/lib/format'
import { problemMessage } from '@/lib/problems'
import { useAccount, useEntries, type EntryFilters } from '@/lib/queries'
import { ENTRY_KINDS, type EntryKind, type Organization } from '@/lib/types'

export function EntriesPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Entries key={active.id} organization={active} />
}

const DAY = /^\d{4}-\d{2}-\d{2}$/

/** The filters live in the address, so that a wallet or an account can link to its own entries. */
function useFilters(): [EntryFilters, (next: Partial<EntryFilters>) => void] {
  const [params, setParams] = useSearchParams()
  const filters = useMemo<EntryFilters>(() => {
    const kind = params.get('kind') ?? ''
    const from = params.get('from') ?? ''
    const to = params.get('to') ?? ''
    return {
      accountId: params.get('accountId') ?? '',
      kind: (ENTRY_KINDS as readonly string[]).includes(kind) ? (kind as EntryKind) : '',
      from: DAY.test(from) ? from : '',
      to: DAY.test(to) ? to : '',
    }
  }, [params])
  const update = (next: Partial<EntryFilters>) => {
    const merged = { ...filters, ...next }
    const search = new URLSearchParams()
    for (const [name, value] of Object.entries(merged)) {
      if (value !== '') search.set(name, value)
    }
    setParams(search, { replace: true })
  }
  return [filters, update]
}

function Entries({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const navigate = useNavigate()
  const [filters, setFilters] = useFilters()
  const entries = useEntries(organization.id, filters)
  const filteredAccount = useAccount(organization.id, filters.accountId)
  const canRecord = organization.permissions.includes('entries.record')
  const items = entries.data?.pages.flatMap((page) => page.items) ?? []
  const filtered = filters.accountId !== '' || filters.kind !== '' || filters.from !== '' || filters.to !== ''

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('entries.title')} description={t('entries.description')} />
        {canRecord && (
          <Button onClick={() => void navigate('/entries/new')}>
            <Plus className="size-4" aria-hidden />
            {t('entries.new')}
          </Button>
        )}
      </div>
      <div className="mt-8 flex flex-col gap-6">
        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-72 flex-1">
            <Field label={t('entries.filters.account')} htmlFor="entryAccount">
              {filters.accountId === '' ? (
                <AccountPicker
                  organizationId={organization.id}
                  id="entryAccount"
                  label={t('entries.filters.account')}
                  value={null}
                  onChange={(account) => setFilters({ accountId: account?.id ?? '' })}
                />
              ) : (
                <div className="flex h-9 items-center justify-between gap-2 rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm">
                  <span id="entryAccount" className="min-w-0 truncate">
                    {filteredAccount.data === undefined ? (
                      <span className="font-mono text-xs">{filters.accountId}</span>
                    ) : (
                      t('common.codeAndName', { code: filteredAccount.data.code, name: accountName(t, filteredAccount.data) })
                    )}
                  </span>
                  <button
                    type="button"
                    aria-label={t('entries.filters.clearAccount')}
                    className="rounded p-0.5 text-neutral-500 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
                    onClick={() => setFilters({ accountId: '' })}
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
              )}
            </Field>
          </div>
          <div className="w-40">
            <Field label={t('entries.filters.kind')} htmlFor="entryKind">
              <Select id="entryKind" value={filters.kind} onChange={(event) => setFilters({ kind: event.target.value as EntryKind | '' })}>
                <option value="">{t('entries.filters.all')}</option>
                {ENTRY_KINDS.map((kind) => (
                  <option key={kind} value={kind}>
                    {t(`entryKinds.${kind}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('entries.filters.from')} htmlFor="entryFrom">
              <Input id="entryFrom" type="date" value={filters.from} max={filters.to || undefined} onChange={(event) => setFilters({ from: event.target.value })} />
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('entries.filters.to')} htmlFor="entryTo">
              <Input id="entryTo" type="date" value={filters.to} min={filters.from || undefined} onChange={(event) => setFilters({ to: event.target.value })} />
            </Field>
          </div>
        </div>
        {entries.isPending && <p className="text-sm text-neutral-500">{t('app.loading')}</p>}
        {entries.isError && <Alert tone="error">{problemMessage(t, entries.error)}</Alert>}
        {entries.isSuccess && items.length === 0 && <Alert>{filtered ? t('entries.empty') : t('entries.emptyAll')}</Alert>}
        {items.length > 0 && (
          <Card className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">{t('entries.columns.recordedAt')}</th>
                  <th scope="col" className="py-2 pr-4 font-medium">{t('entries.columns.description')}</th>
                  <th scope="col" className="py-2 pr-4 font-medium">{t('entries.columns.kind')}</th>
                  <th scope="col" className="py-2 pr-4 font-medium">{t('entries.columns.lines')}</th>
                  <th scope="col" className="py-2 pr-6 text-right font-medium">{t('entries.columns.amount')}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((entry) => (
                  <tr key={entry.id}>
                    <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">{formatDateTime(entry.recordedAt, i18n.language)}</td>
                    <td className="py-2.5 pr-4">
                      <Link to={`/entries/${entry.id}`} className="font-medium text-accent-700 hover:underline">
                        {entry.description}
                      </Link>
                      {entry.reversedBy !== null && <div className="text-xs text-neutral-500">{t('entries.reversedNote')}</div>}
                    </td>
                    <td className="py-2.5 pr-4">
                      <EntryKindBadge kind={entry.kind} />
                    </td>
                    <td className="py-2.5 pr-4 text-neutral-600">{entry.lineCount}</td>
                    <td className="py-2.5 pr-6 text-right">
                      {entry.totals.map((total) => (
                        <div key={total.currency}>
                          <Money organizationId={organization.id} amount={total.amount} currency={total.currency} />
                        </div>
                      ))}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        )}
        {items.length > 0 && (
          <div className="flex items-center gap-4">
            {entries.hasNextPage && (
              <Button variant="secondary" disabled={entries.isFetchingNextPage} onClick={() => void entries.fetchNextPage()}>
                {entries.isFetchingNextPage ? t('entries.loadingMore') : t('entries.loadMore')}
              </Button>
            )}
            <span className="text-xs text-neutral-500">{t('entries.shown', { count: items.length })}</span>
          </div>
        )}
      </div>
    </div>
  )
}
