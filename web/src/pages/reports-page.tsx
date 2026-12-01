import { useState } from 'react'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import {
  CsvDownloadButton,
  isValidPeriod,
  PeriodPicker,
  ReportChecks,
  thisMonthPeriod,
} from '@/components/report-parts'
import { Alert } from '@/components/ui/alert'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { cn } from '@/lib/cn'
import { formatDateTime } from '@/lib/format'
import { reportQuery, useCurrencies, useTrialBalance, type ReportPeriod } from '@/lib/queries'
import type { Organization, TrialBalance } from '@/lib/types'

/**
 * The reports: the trial balance here, and each account's and wallet's statement, and each merchant's settlement, on
 * their own pages. They are management reports of this product, made with its example chart.
 */
export function ReportsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Reports key={active.id} organization={active} />
}

function Reports({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const currencies = useCurrencies(organization.id)
  const [currency, setCurrency] = useState('COP')
  const [period, setPeriod] = useState<ReportPeriod>(thisMonthPeriod)
  const valid = isValidPeriod(period)
  const report = useTrialBalance(organization.id, currency, period, valid)
  const query = valid ? reportQuery(period, { currency }) : ''

  return (
    <div>
      <PageHeader title={t('reports.title')} description={t('reports.description')} />
      <div className="mt-4">
        <Alert>{t('reports.note')}</Alert>
      </div>
      <div className="mt-6">
        <Card>
          <CardHeader title={t('trialBalance.title')} description={t('trialBalance.hint')} />
          <CardBody className="flex flex-col gap-5">
            <div className="flex flex-wrap items-end justify-between gap-3">
              <div className="flex flex-wrap items-end gap-3">
                <div className="w-32">
                  <Field label={t('trialBalance.currency')} htmlFor="trialBalanceCurrency">
                    <Select
                      id="trialBalanceCurrency"
                      value={currency}
                      onChange={(event) => setCurrency(event.target.value)}
                    >
                      {(currencies.data?.items ?? [{ code: 'COP', minorUnits: 2 }]).map((item) => (
                        <option key={item.code} value={item.code}>
                          {item.code}
                        </option>
                      ))}
                    </Select>
                  </Field>
                </div>
                <PeriodPicker id="trialBalance" period={period} onChange={setPeriod} />
              </div>
              <CsvDownloadButton
                organizationId={organization.id}
                path={`/reports/trial-balance.csv?${query}`}
                fallbackName="trial-balance.csv"
                disabled={!valid}
              />
            </div>
            {!valid && <Alert tone="error">{t('reports.period.invalid')}</Alert>}
            {valid && report.isPending && <LoadingState />}
            {valid && report.isError && <ErrorState of={report} />}
            {report.data !== undefined && (
              <>
                <p className="text-xs text-neutral-500">
                  {t('trialBalance.asOf', { date: formatDateTime(report.data.asOf, i18n.language) })}
                </p>
                <ReportChecks organizationId={organization.id} currency={currency} checks={report.data.checks} />
                {!report.data.balanced && <Alert tone="error">{t('trialBalance.notBalanced')}</Alert>}
              </>
            )}
          </CardBody>
          {report.data !== undefined && <Rows organization={organization} report={report.data} />}
        </Card>
      </div>
      <p className="mt-6 text-sm text-neutral-600">
        {t('reports.elsewhere')}{' '}
        <Link to="/accounts" className="font-medium text-accent-700 hover:underline">
          {t('nav.accounts')}
        </Link>
        {' · '}
        <Link to="/wallets" className="font-medium text-accent-700 hover:underline">
          {t('nav.wallets')}
        </Link>
      </p>
    </div>
  )
}

function Rows({ organization, report }: { organization: Organization; report: TrialBalance }) {
  const { t } = useTranslation()
  const money = (amount: number) => (
    <Money organizationId={organization.id} amount={amount} currency={report.currency} />
  )
  return (
    <DataTable label={t('trialBalance.title')}>
      <thead className="border-y border-neutral-200 text-xs text-neutral-500">
        <tr>
          <th scope="col" className="py-2 pr-4 pl-6 font-medium">
            {t('trialBalance.columns.account')}
          </th>
          <th scope="col" className="py-2 pr-4 font-medium">
            {t('trialBalance.columns.side')}
          </th>
          <th scope="col" className="py-2 pr-4 text-right font-medium">
            {t('trialBalance.columns.opening')}
          </th>
          <th scope="col" className="py-2 pr-4 text-right font-medium">
            {t('trialBalance.columns.debits')}
          </th>
          <th scope="col" className="py-2 pr-4 text-right font-medium">
            {t('trialBalance.columns.credits')}
          </th>
          <th scope="col" className="py-2 pr-6 text-right font-medium">
            {t('trialBalance.columns.closing')}
          </th>
        </tr>
      </thead>
      <tbody className="divide-y divide-neutral-100">
        {report.rows.map((row) => {
          const group = row.kind === 'group'
          const target = row.walletId !== null ? `/wallets/${row.walletId}` : `/accounts/${row.accountId}`
          return (
            <tr key={row.accountId} className={cn(group && 'bg-neutral-50 font-medium')}>
              <td className="py-2 pr-4 pl-6" style={{ paddingLeft: `${String(1.5 + row.level * 1.25)}rem` }}>
                <Link to={target} className="hover:underline">
                  {t('common.codeAndName', {
                    code: row.code,
                    name: row.purpose === null ? row.name : t(`accountPurposes.${row.purpose}`),
                  })}
                </Link>
              </td>
              <td className="py-2 pr-4 text-neutral-600">{t(`normalSides.${row.normalSide}`)}</td>
              <td className="py-2 pr-4 text-right">{money(row.openingBalance)}</td>
              <td className="py-2 pr-4 text-right">{money(row.debits)}</td>
              <td className="py-2 pr-4 text-right">{money(row.credits)}</td>
              <td className="py-2 pr-6 text-right">{money(row.closingBalance)}</td>
            </tr>
          )
        })}
        <tr className="border-t-2 border-neutral-300 font-semibold">
          <td className="py-2 pr-4 pl-6">{t('trialBalance.totals')}</td>
          <td />
          <td />
          <td className="py-2 pr-4 text-right">{money(report.totalDebits)}</td>
          <td className="py-2 pr-4 text-right">{money(report.totalCredits)}</td>
          <td />
        </tr>
      </tbody>
    </DataTable>
  )
}
