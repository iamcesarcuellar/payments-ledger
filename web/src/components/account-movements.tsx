import { useState } from 'react'
import { DateTime } from '@/components/date-time'
import { LoadMore } from '@/components/ui/load-more'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Money } from '@/components/money'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { formatDateTime } from '@/lib/format'
import { useAccountMovements, useMovementSummary, type MovementPeriod } from '@/lib/queries'
import type { Organization, ProjectionFreshness } from '@/lib/types'

/** A day of the reader's calendar as a date input holds it (YYYY-MM-DD). */
function calendarDay(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${String(date.getFullYear())}-${month}-${day}`
}

/** The reader's current month so far: from its first day to today. */
function thisMonth(): MovementPeriod {
  const today = new Date()
  return { from: calendarDay(new Date(today.getFullYear(), today.getMonth(), 1)), to: calendarDay(today) }
}

/**
 * The movements of one posting account in a period of the reader's calendar: the period's opening and closing balances on
 * the account's normal side, its debits and credits, and each movement with the balance it left. They are read from a
 * projection a consumer builds from the event log, so the card says how far that projection has come.
 */
export function AccountMovementsCard({
  organization,
  accountId,
  currency,
}: {
  organization: Organization
  accountId: string
  currency: string
}) {
  const { t } = useTranslation()
  const [period, setPeriod] = useState<MovementPeriod>(thisMonth)
  const valid = period.from === '' || period.to === '' || period.from <= period.to
  const movements = useAccountMovements(organization.id, accountId, period, valid)
  const summary = useMovementSummary(organization.id, accountId, period, valid)
  const items = movements.data?.pages.flatMap((page) => page.items) ?? []
  const projection = movements.data?.pages[0]?.projection ?? summary.data?.projection
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency={currency} className={className} />
  )

  return (
    <Card>
      <CardHeader title={t('movements.title')} description={t('movements.hint')} />
      <CardBody className="flex flex-col gap-5">
        <div className="flex flex-wrap items-end gap-3">
          <div className="w-44">
            <Field label={t('movements.from')} htmlFor="movementsFrom">
              <Input
                id="movementsFrom"
                type="date"
                value={period.from}
                max={period.to || undefined}
                onChange={(event) => {
                  const from = event.target.value
                  setPeriod((current) => ({ ...current, from }))
                }}
              />
            </Field>
          </div>
          <div className="w-44">
            <Field label={t('movements.to')} htmlFor="movementsTo">
              <Input
                id="movementsTo"
                type="date"
                value={period.to}
                min={period.from || undefined}
                onChange={(event) => {
                  const to = event.target.value
                  setPeriod((current) => ({ ...current, to }))
                }}
              />
            </Field>
          </div>
          <Button variant="ghost" onClick={() => setPeriod(thisMonth())}>
            {t('movements.thisMonth')}
          </Button>
        </div>
        {!valid && <Alert tone="error">{t('movements.invalidPeriod')}</Alert>}
        {valid && summary.isError && <ErrorState of={summary} />}
        {valid && summary.data !== undefined && (
          <dl className="flex flex-wrap gap-x-10 gap-y-3">
            <div>
              <dt className="text-xs text-neutral-500">{t('movements.summary.opening')}</dt>
              <dd>{money(summary.data.openingBalance, 'text-lg font-semibold')}</dd>
            </div>
            <div>
              <dt className="text-xs text-neutral-500">{t('movements.summary.debits')}</dt>
              <dd className="pt-1">{money(summary.data.debits)}</dd>
            </div>
            <div>
              <dt className="text-xs text-neutral-500">{t('movements.summary.credits')}</dt>
              <dd className="pt-1">{money(summary.data.credits)}</dd>
            </div>
            <div>
              <dt className="text-xs text-neutral-500">{t('movements.summary.closing')}</dt>
              <dd>{money(summary.data.closingBalance, 'text-lg font-semibold')}</dd>
            </div>
            <div>
              <dt className="text-xs text-neutral-500">{t('movements.summary.count')}</dt>
              <dd className="pt-1 tabular-nums">{summary.data.movements}</dd>
            </div>
          </dl>
        )}
        {valid && projection !== undefined && <Freshness projection={projection} />}
        {valid && movements.isPending && <LoadingState />}
        {valid && movements.isError && <ErrorState of={movements} />}
        {valid && movements.isSuccess && items.length === 0 && (
          <p className="text-sm text-neutral-600">{t('movements.empty')}</p>
        )}
      </CardBody>
      {valid && items.length > 0 && (
        <>
          <DataTable label={t('movements.title')}>
            <thead className="border-y border-neutral-200 text-xs text-neutral-500">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                  {t('movements.columns.recordedAt')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('movements.columns.entry')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('movements.columns.debit')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('movements.columns.credit')}
                </th>
                <th scope="col" className="py-2 pr-6 text-right font-medium">
                  {t('movements.columns.balanceAfter')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {items.map((movement) => (
                <tr key={`${movement.entryId}/${String(movement.lineNumber)}`}>
                  <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                    <DateTime value={movement.recordedAt} />
                  </td>
                  <td className="py-2.5 pr-4">
                    <Link
                      to={`/entries/${movement.entryId}`}
                      title={t('movements.openEntry')}
                      className="inline-flex rounded-full hover:opacity-80 focus-visible:outline-2 focus-visible:outline-accent-600"
                    >
                      <EntryKindBadge kind={movement.entryKind} />
                    </Link>
                  </td>
                  <td className="py-2.5 pr-4 text-right">{movement.side === 'debit' && money(movement.amount)}</td>
                  <td className="py-2.5 pr-4 text-right">{movement.side === 'credit' && money(movement.amount)}</td>
                  <td className="py-2.5 pr-6 text-right">{money(movement.balanceAfter)}</td>
                </tr>
              ))}
            </tbody>
          </DataTable>
          <div className="flex items-center gap-4 border-t border-neutral-200 px-6 py-3">
            <LoadMore
              hasNextPage={movements.hasNextPage}
              isFetchingNextPage={movements.isFetchingNextPage}
              fetchNextPage={movements.fetchNextPage}
              shown={items.length}
            />
          </div>
        </>
      )}
    </Card>
  )
}

/** How far the projection the movements come from has come: rebuilt right now, complete, or behind the ledger. */
function Freshness({ projection }: { projection: ProjectionFreshness }) {
  const { t, i18n } = useTranslation()
  if (projection.status === 'rebuilding') {
    return <Alert tone="warning">{t('movements.freshness.rebuilding')}</Alert>
  }
  if (projection.complete) {
    return (
      <p className="text-xs text-neutral-500">
        {t('movements.freshness.complete', { date: formatDateTime(projection.checkedAt, i18n.language) })}
      </p>
    )
  }
  return (
    <Alert tone="warning">
      {t('movements.freshness.behind', { date: formatDateTime(projection.upToDate, i18n.language) })}
    </Alert>
  )
}
