import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Money } from '@/components/money'
import { CsvDownloadButton, isValidPeriod, PeriodPicker, ReportChecks, thisMonthPeriod } from '@/components/report-parts'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { formatDateTime } from '@/lib/format'
import { problemMessage } from '@/lib/problems'
import { reportQuery, useStatement, type ReportPeriod } from '@/lib/queries'
import type { Organization, StatementCoverage } from '@/lib/types'

/**
 * The statement of an account, or of a wallet by its account, for a period of the reader's calendar: the balance before
 * it, each movement with the balance after it (oldest first), the period's debits and credits and the balance at its end,
 * with the equality that ties them. It is read from the movements projection, so it says how far it is up to date, and
 * is complete only once the period has ended and the projection holds every line of it. The CSV carries the whole period.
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
  const { t, i18n } = useTranslation()
  const [period, setPeriod] = useState<ReportPeriod>(thisMonthPeriod)
  const valid = isValidPeriod(period)
  const statement = useStatement(organization.id, subject, period, valid)
  const first = statement.data?.pages[0]
  const items = statement.data?.pages.flatMap((page) => page.items) ?? []
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency={currency} className={className} />
  )
  const query = valid ? reportQuery(period, 'walletId' in subject ? { walletId: subject.walletId } : { accountId: subject.accountId }) : ''

  return (
    <Card className="overflow-x-auto">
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
        {valid && statement.isError && <Alert tone="error">{problemMessage(t, statement.error)}</Alert>}
        {valid && statement.isPending && <p className="text-sm text-neutral-500">{t('app.loading')}</p>}
        {first !== undefined && (
          <>
            <dl className="flex flex-wrap gap-x-10 gap-y-3">
              <div>
                <dt className="text-xs text-neutral-500">{t('statement.opening')}</dt>
                <dd>{money(first.openingBalance, 'text-lg font-semibold')}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-500">{t('statement.debits')}</dt>
                <dd className="pt-1">{money(first.debits)}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-500">{t('statement.credits')}</dt>
                <dd className="pt-1">{money(first.credits)}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-500">{t('statement.closing')}</dt>
                <dd>{money(first.closingBalance, 'text-lg font-semibold')}</dd>
              </div>
              <div>
                <dt className="text-xs text-neutral-500">{t('statement.movements')}</dt>
                <dd className="pt-1 tabular-nums">{first.movements}</dd>
              </div>
            </dl>
            <div className="flex flex-col gap-2">
              <p className="text-xs text-neutral-500">{t(`statement.equality.${first.normalSide}`)}</p>
              <ReportChecks organizationId={organization.id} currency={currency} checks={[first.check]} />
            </div>
            <Coverage coverage={first.coverage} />
          </>
        )}
        {first !== undefined && items.length === 0 && <p className="text-sm text-neutral-600">{t('statement.empty')}</p>}
      </CardBody>
      {items.length > 0 && (
        <>
          <table className="w-full text-left text-sm">
            <thead className="border-y border-neutral-200 text-xs text-neutral-500">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">{t('statement.columns.recordedAt')}</th>
                <th scope="col" className="py-2 pr-4 font-medium">{t('statement.columns.entry')}</th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">{t('statement.columns.debit')}</th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">{t('statement.columns.credit')}</th>
                <th scope="col" className="py-2 pr-6 text-right font-medium">{t('statement.columns.balanceAfter')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {items.map((line) => (
                <tr key={`${line.entryId}/${String(line.lineNumber)}`}>
                  <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">{formatDateTime(line.recordedAt, i18n.language)}</td>
                  <td className="py-2.5 pr-4">
                    <Link
                      to={`/entries/${line.entryId}`}
                      title={t('statement.openEntry')}
                      className="inline-flex rounded-full hover:opacity-80 focus-visible:outline-2 focus-visible:outline-accent-600"
                    >
                      <EntryKindBadge kind={line.entryKind} />
                    </Link>
                  </td>
                  <td className="py-2.5 pr-4 text-right">{line.side === 'debit' && money(line.amount)}</td>
                  <td className="py-2.5 pr-4 text-right">{line.side === 'credit' && money(line.amount)}</td>
                  <td className="py-2.5 pr-6 text-right">{money(line.balanceAfter)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="flex items-center gap-4 border-t border-neutral-200 px-6 py-3">
            {statement.hasNextPage && (
              <Button variant="secondary" disabled={statement.isFetchingNextPage} onClick={() => void statement.fetchNextPage()}>
                {statement.isFetchingNextPage ? t('statement.loadingMore') : t('statement.loadMore')}
              </Button>
            )}
            <span className="text-xs text-neutral-500">{t('statement.shown', { count: items.length, total: first?.movements ?? 0 })}</span>
          </div>
        </>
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
      {t(`statement.coverage.${coverage.reason ?? 'projection_behind'}`, { date: formatDateTime(coverage.upToDate, i18n.language) })}
    </Alert>
  )
}
