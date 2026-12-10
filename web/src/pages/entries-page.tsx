import { Plus, X } from 'lucide-react'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountPicker } from '@/components/account-picker'
import { Actor } from '@/components/actor'
import { DateTime } from '@/components/date-time'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { DataTable } from '@/components/ui/data-table'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { LoadMore } from '@/components/ui/load-more'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { accountName } from '@/lib/accounts'
import { originLink, ORIGIN_TYPES } from '@/lib/origins'
import { useAccount, useEntries, type EntryFilters } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import { ENTRY_KINDS, type ActorKind, type EntryKind, type Organization } from '@/lib/types'

export function EntriesPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Entries key={active.id} organization={active} />
}

const DAY = /^\d{4}-\d{2}-\d{2}$/
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const ACTOR_KINDS: ActorKind[] = ['person', 'token', 'system']

/** The filters live in the address, so that a wallet, an account, an operation or the dashboard can link to its entries. */
function useFilters(): [EntryFilters, (next: Partial<EntryFilters>) => void] {
  const [params, setParams] = useSearchParams()
  const filters = useMemo<EntryFilters>(() => {
    const kind = params.get('kind') ?? ''
    const from = params.get('from') ?? ''
    const to = params.get('to') ?? ''
    const originType = params.get('originType') ?? ''
    const originId = params.get('originId') ?? ''
    const recordedByKind = params.get('recordedByKind') ?? ''
    return {
      accountId: params.get('accountId') ?? '',
      kind: (ENTRY_KINDS as readonly string[]).includes(kind) ? (kind as EntryKind) : '',
      from: DAY.test(from) ? from : '',
      to: DAY.test(to) ? to : '',
      originType: (ORIGIN_TYPES as readonly string[]).includes(originType) ? originType : '',
      originId: UUID.test(originId) ? originId : '',
      recordedByKind: (ACTOR_KINDS as string[]).includes(recordedByKind) ? (recordedByKind as ActorKind) : '',
    }
  }, [params])
  const update = (next: Partial<EntryFilters>) => {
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

/**
 * The entry explorer (ADR 118): newest first, filtered by account, kind, origin (the operation an entry comes from),
 * period and who recorded it (a person, an API token or the system). Each entry links to its operation, its reversal and
 * its seal.
 */
function Entries({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [filters, setFilters] = useFilters()
  const entries = useEntries(organization.id, filters)
  const filteredAccount = useAccount(organization.id, filters.accountId)
  const canRecord = organization.permissions.includes('entries.record')
  const items = entries.data?.pages.flatMap((page) => page.items) ?? []
  const filtered = Object.values(filters).some((value) => value !== '')

  return (
    <div>
      <div className="flex flex-wrap items-start justify-between gap-4">
        <PageHeader title={t('entries.title')} description={t('entries.description')} />
        {canRecord && (
          <Button onClick={() => void navigate('/entries/new')}>
            <Plus className="size-4" aria-hidden />
            {t('entries.new')}
          </Button>
        )}
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {/* Aligned at the top: the field with a hint under it keeps its box level with the others. */}
        <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,11rem),1fr))] items-start gap-3">
          <div className="col-span-full sm:col-span-2">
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
                      t('common.codeAndName', {
                        code: filteredAccount.data.code,
                        name: accountName(t, filteredAccount.data),
                      })
                    )}
                  </span>
                  <button
                    type="button"
                    aria-label={t('entries.filters.clearAccount')}
                    className="rounded p-0.5 text-neutral-600 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
                    onClick={() => setFilters({ accountId: '' })}
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
              )}
            </Field>
          </div>
          <Field label={t('entries.filters.kind')} htmlFor="entryKind">
            <Select
              id="entryKind"
              value={filters.kind}
              onChange={(event) => setFilters({ kind: event.target.value as EntryKind | '' })}
            >
              <option value="">{t('entries.filters.all')}</option>
              {ENTRY_KINDS.map((kind) => (
                <option key={kind} value={kind}>
                  {t(`entryKinds.${kind}`)}
                </option>
              ))}
            </Select>
          </Field>
          <Field label={t('entries.filters.recordedBy')} htmlFor="entryRecordedBy">
            <Select
              id="entryRecordedBy"
              value={filters.recordedByKind}
              onChange={(event) => setFilters({ recordedByKind: event.target.value as ActorKind | '' })}
            >
              <option value="">{t('entries.filters.anyone')}</option>
              {ACTOR_KINDS.map((kind) => (
                <option key={kind} value={kind}>
                  {t(`actorKinds.${kind}`)}
                </option>
              ))}
            </Select>
          </Field>
          <Field label={t('entries.filters.from')} htmlFor="entryFrom">
            <Input
              id="entryFrom"
              type="date"
              value={filters.from}
              max={filters.to || undefined}
              onChange={(event) => setFilters({ from: event.target.value })}
            />
          </Field>
          <Field label={t('entries.filters.to')} htmlFor="entryTo">
            <Input
              id="entryTo"
              type="date"
              value={filters.to}
              min={filters.from || undefined}
              onChange={(event) => setFilters({ to: event.target.value })}
            />
          </Field>
          <Field label={t('entries.filters.originType')} htmlFor="entryOriginType">
            <Select
              id="entryOriginType"
              value={filters.originType}
              onChange={(event) => setFilters({ originType: event.target.value })}
            >
              <option value="">{t('entries.filters.anyOrigin')}</option>
              {ORIGIN_TYPES.map((type) => (
                <option key={type} value={type}>
                  {t(`originTypes.${type}`)}
                </option>
              ))}
            </Select>
          </Field>
          <Field label={t('entries.filters.originId')} htmlFor="entryOriginId" hint={t('entries.filters.originIdHint')}>
            <Input
              id="entryOriginId"
              defaultValue={filters.originId}
              spellCheck={false}
              onBlur={(event) => {
                const value = event.target.value.trim()
                setFilters({ originId: UUID.test(value) ? value : '' })
              }}
            />
          </Field>
        </div>
        {entries.isPending && <LoadingState />}
        {entries.isError && <ErrorState of={entries} />}
        {entries.isSuccess && items.length === 0 && (
          <EmptyState
            action={
              filtered ? (
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() =>
                    setFilters({
                      accountId: '',
                      kind: '',
                      from: '',
                      to: '',
                      originType: '',
                      originId: '',
                      recordedByKind: '',
                    })
                  }
                >
                  {t('entries.clearFilters')}
                </Button>
              ) : canRecord ? (
                <Button size="sm" onClick={() => void navigate('/entries/new')}>
                  {t('entries.new')}
                </Button>
              ) : undefined
            }
          >
            {filtered ? t('entries.empty') : t('entries.emptyAll')}
          </EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('entries.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-600">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('entries.columns.recordedAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('entries.columns.description')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('entries.columns.kind')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('entries.columns.lines')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('entries.columns.recordedBy')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('entries.columns.links')}
                  </th>
                  <th scope="col" className="py-2 pr-6 text-right font-medium">
                    {t('entries.columns.amount')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((entry) => {
                  const operation = entry.origin === null ? null : originLink(entry.origin)
                  return (
                    <tr key={entry.id}>
                      <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                        <DateTime value={entry.recordedAt} />
                      </td>
                      <td className="max-w-xs py-2.5 pr-4">
                        <Link
                          to={`/entries/${entry.id}`}
                          className="font-medium break-words text-accent-700 hover:underline"
                        >
                          {systemText(t, entry.description)}
                        </Link>
                      </td>
                      <td className="py-2.5 pr-4">
                        <EntryKindBadge kind={entry.kind} />
                      </td>
                      <td className="py-2.5 pr-4 text-neutral-600 tabular-nums">{entry.lineCount}</td>
                      <td className="py-2.5 pr-4">
                        <Actor organization={organization} id={entry.recordedBy} />
                      </td>
                      <td className="py-2.5 pr-4">
                        <ul className="flex flex-col gap-0.5 text-xs">
                          {operation !== null && (
                            <li>
                              <Link to={operation} className="text-accent-700 hover:underline">
                                {t('entries.links.operation')}
                              </Link>
                            </li>
                          )}
                          {entry.reverses !== null && (
                            <li>
                              <Link to={`/entries/${entry.reverses}`} className="text-accent-700 hover:underline">
                                {t('entries.links.reverses')}
                              </Link>
                            </li>
                          )}
                          {entry.reversedBy !== null && (
                            <li>
                              <Link to={`/entries/${entry.reversedBy}`} className="text-accent-700 hover:underline">
                                {t('entries.links.reversedBy')}
                              </Link>
                            </li>
                          )}
                          <li>
                            {entry.sealNumber === null ? (
                              <span className="text-neutral-600">{t('entries.links.notSealed')}</span>
                            ) : (
                              <Link to={`/seals/${entry.sealNumber}`} className="text-accent-700 hover:underline">
                                {t('entries.links.seal', { number: entry.sealNumber })}
                              </Link>
                            )}
                          </li>
                        </ul>
                      </td>
                      <td className="py-2.5 pr-6 text-right">
                        {entry.totals.map((total) => (
                          <div key={total.currency}>
                            <Money organizationId={organization.id} amount={total.amount} currency={total.currency} />
                          </div>
                        ))}
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </DataTable>
          </Card>
        )}
        {items.length > 0 && (
          <LoadMore
            hasNextPage={entries.hasNextPage}
            isFetchingNextPage={entries.isFetchingNextPage}
            fetchNextPage={entries.fetchNextPage}
            shown={items.length}
          />
        )}
      </div>
    </div>
  )
}
