import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { DateTime } from '@/components/date-time'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Money } from '@/components/money'
import {
  CsvDownloadButton,
  isValidPeriod,
  PeriodPicker,
  ReportChecks,
  thisMonthPeriod,
} from '@/components/report-parts'
import { StatementT } from '@/components/t-account'
import { Alert } from '@/components/ui/alert'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { DataTable } from '@/components/ui/data-table'
import { LoadMore } from '@/components/ui/load-more'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { cn } from '@/lib/cn'
import { formatDateTime } from '@/lib/format'
import { reportQuery, useStatement, type ReportPeriod } from '@/lib/queries'
import type { Organization, StatementCoverage } from '@/lib/types'

/**
 * The statement of an account, or of a wallet by its account, for a period of the reader's calendar: the balance before
 * it, each movement with the balance after it (oldest first), the period's debits and credits and the balance at its end,
 * with the equality that ties them. It is read from the movements projection, so it says how far it is up to date, and
 * is complete only once the period has ended and the projection holds every line of it. The CSV carries the whole period.
 * The same information shows as a T account (ADR 118): the opening balance on the account's side, the movements on each
 * side, the totals and the closing balance.
 */
export function AccountStatementCard({
  organization,
  subject,
  currency,
}: {
  organization: Organization
  subject: { accountId: string } | { walletId: string }
  currency: string
}) {
  const { t } = useTranslation()
  const [period, setPeriod] = useState<ReportPeriod>(thisMonthPeriod)
  const [view, setView] = useState<'table' | 't'>('table')
  const valid = isValidPeriod(period)
  const statement = useStatement(organization.id, subject, period, valid)
  const first = statement.data?.pages[0]
  const items = statement.data?.pages.flatMap((page) => page.items) ?? []
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency={currency} className={className} />
  )
  const query = valid
    ? reportQuery(period, 'walletId' in subject ? { walletId: subject.walletId } : { accountId: subject.accountId })
    : ''

  return (
    <Card>
      <CardHeader title={t('statement.title')} description={t('statement.hint')} />
      <CardBody className="flex flex-col gap-5">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <PeriodPicker id="statement" period={period} onChange={setPeriod} />
          <CsvDownloadButton
            organizationId={organization.id}
            path={`/reports/statement.csv?${query}`}
            fallbackName="statement.csv"
            disabled={!valid}
          />
        </div>
        {!valid && <Alert tone="error">{t('reports.period.invalid')}</Alert>}
        {valid && statement.isError && <ErrorState of={statement} />}
        {valid && statement.isPending && <LoadingState />}
        {first !== undefined && (
          <>
            <dl className="flex flex-wrap gap-x-10 gap-y-3">
              <div>
                <dt className="text-xs text-neutral-600">{t('statement.opening')}</dt>
                <dd>{money(first.openingBalance, 'text-lg font-semibold')}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-600">{t('statement.debits')}</dt>
                <dd className="pt-1">{money(first.debits)}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-600">{t('statement.credits')}</dt>
                <dd className="pt-1">{money(first.credits)}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-600">{t('statement.closing')}</dt>
                <dd>{money(first.closingBalance, 'text-lg font-semibold')}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-600">{t('statement.movements')}</dt>
                <dd className="pt-1 tabular-nums">{first.movements}</dd>
              </div>
            </dl>
            <div className="flex flex-col gap-2">
              <p className="text-xs text-neutral-600">{t(`statement.equality.${first.normalSide}`)}</p>
              <ReportChecks organizationId={organization.id} currency={currency} checks={[first.check]} />
            </div>
            <Coverage coverage={first.coverage} />
            <fieldset className="flex flex-wrap items-center gap-2">
              <legend className="sr-only">{t('statement.view')}</legend>
              {(['table', 't'] as const).map((option) => (
                <label
                  key={option}
                  className={cn(
                    'cursor-pointer rounded-md border px-3 py-1.5 text-sm focus-within:outline-2 focus-within:outline-accent-600',
                    option === view
                      ? 'border-accent-600 bg-accent-50 font-medium text-accent-700'
                      : 'border-neutral-300 bg-white',
                  )}
                >
                  <input
                    type="radio"
                    name="statement-view"
                    value={option}
                    checked={option === view}
                    onChange={() => setView(option)}
                    className="sr-only"
                  />
                  {t(`statement.views.${option}`)}
                </label>
              ))}
            </fieldset>
            {view === 't' && (
              <StatementT
                organization={organization}
                currency={currency}
                normalSide={first.normalSide}
                opening={first.openingBalance}
                closing={first.closingBalance}
                debits={first.debits}
                credits={first.credits}
                lines={items}
              />
            )}
          </>
        )}
        {first !== undefined && items.length === 0 && <EmptyState>{t('statement.empty')}</EmptyState>}
      </CardBody>
      {items.length > 0 && view === 'table' && (
        <DataTable label={t('statement.title')}>
          <thead className="border-y border-neutral-200 text-xs text-neutral-600">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('statement.columns.recordedAt')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('statement.columns.entry')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('statement.columns.debit')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('statement.columns.credit')}
              </th>
              <th scope="col" className="py-2 pr-6 text-right font-medium">
                {t('statement.columns.balanceAfter')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((line) => (
              <tr key={`${line.entryId}/${String(line.lineNumber)}`}>
                <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                  <DateTime value={line.recordedAt} />
                </td>
                <td className="py-2.5 pr-4">
                  {/* Its name is the kind it shows, then what it does: the visible text is part of the accessible name. */}
                  <Link
                    to={`/entries/${line.entryId}`}
                    title={t('statement.openEntry')}
                    className="inline-flex rounded-full hover:opacity-80 focus-visible:outline-2 focus-visible:outline-accent-600"
                  >
                    <EntryKindBadge kind={line.entryKind} />
                    <span className="sr-only">{t('statement.openEntry')}</span>
                  </Link>
                </td>
                <td className="py-2.5 pr-4 text-right">{line.side === 'debit' && money(line.amount)}</td>
                <td className="py-2.5 pr-4 text-right">{line.side === 'credit' && money(line.amount)}</td>
                <td className="py-2.5 pr-6 text-right">{money(line.balanceAfter)}</td>
              </tr>
            ))}
          </tbody>
        </DataTable>
      )}
      {items.length > 0 && (
        <div className="border-t border-neutral-200 px-6 py-3">
          <LoadMore
            hasNextPage={statement.hasNextPage}
            isFetchingNextPage={statement.isFetchingNextPage}
            fetchNextPage={statement.fetchNextPage}
            shown={items.length}
          />
        </div>
      )}
    </Card>
  )
}

/** Whether the statement is complete; when it is not, why, and until when the projection holds every line. */
function Coverage({ coverage }: { coverage: StatementCoverage }) {
  const { t, i18n } = useTranslation()
  if (coverage.complete) {
    return <Alert tone="success">{t('statement.coverage.complete')}</Alert>
  }
  return (
    <Alert tone="warning">
      {t(`statement.coverage.${coverage.reason ?? 'projection_behind'}`, {
        date: formatDateTime(coverage.upToDate, i18n.language),
      })}
    </Alert>
  )
}
