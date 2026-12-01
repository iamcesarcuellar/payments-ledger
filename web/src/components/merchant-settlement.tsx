import { useState, type ReactNode } from 'react'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Money } from '@/components/money'
import {
  CsvDownloadButton,
  isValidPeriod,
  PeriodPicker,
  ReportChecks,
  thisMonthPeriod,
} from '@/components/report-parts'
import { Alert } from '@/components/ui/alert'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { reportQuery, useMerchantSettlement, type ReportPeriod } from '@/lib/queries'
import type { MerchantSettlement, Organization, SettlementCategory, SettlementOperation } from '@/lib/types'

/**
 * A merchant's settlement for a period: what its payments were credited and charged, its returns and refunds, its
 * payouts, what the release schedule still keeps apart at the end, and the wallet's balances, with the equality that ties
 * it to the ledger and every operation with its identifiers. A management report of this product, with no payer's name.
 */
export function MerchantSettlementCard({
  organization,
  walletId,
  currency,
}: {
  organization: Organization
  walletId: string
  currency: string
}) {
  const { t } = useTranslation()
  const [period, setPeriod] = useState<ReportPeriod>(thisMonthPeriod)
  const valid = isValidPeriod(period)
  const settlement = useMerchantSettlement(organization.id, walletId, period, valid)
  const query = valid ? reportQuery(period, { walletId }) : ''

  return (
    <Card>
      <CardHeader title={t('settlement.title')} description={t('settlement.hint')} />
      <CardBody className="flex flex-col gap-5">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <PeriodPicker id="settlement" period={period} onChange={setPeriod} />
          <CsvDownloadButton
            organizationId={organization.id}
            path={`/reports/merchant-settlement.csv?${query}`}
            fallbackName="merchant-settlement.csv"
            disabled={!valid}
          />
        </div>
        {!valid && <Alert tone="error">{t('reports.period.invalid')}</Alert>}
        {valid && settlement.isPending && <LoadingState />}
        {valid && settlement.isError && <ErrorState of={settlement} />}
        {settlement.data !== undefined && (
          <SettlementBody organization={organization} currency={currency} settlement={settlement.data} />
        )}
      </CardBody>
      {settlement.data !== undefined && settlement.data.operations.length > 0 && (
        <Operations organization={organization} currency={currency} operations={settlement.data.operations} />
      )}
    </Card>
  )
}

function SettlementBody({
  organization,
  currency,
  settlement,
}: {
  organization: Organization
  currency: string
  settlement: MerchantSettlement
}) {
  const { t } = useTranslation()
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency={currency} className={className} />
  )
  const { payments, payouts } = settlement
  const line = (label: string, sign: '+' | '−' | '', amount: number, count?: number, muted = false): ReactNode => (
    <tr className={muted ? 'text-neutral-500' : undefined}>
      <td className="py-1.5 pr-4">
        {label}
        {count !== undefined && (
          <span className="ml-2 text-xs text-neutral-500">{t('settlement.count', { count })}</span>
        )}
      </td>
      <td className="w-6 py-1.5 text-right text-neutral-500">{sign}</td>
      <td className="py-1.5 text-right">{money(amount)}</td>
    </tr>
  )
  const category = (label: string, sign: '+' | '−', value: SettlementCategory) =>
    value.count === 0 ? null : line(label, sign, value.amount, value.count)

  return (
    <div className="flex flex-col gap-5">
      <DataTable label={t('settlement.title')} className="max-w-xl">
        <tbody>
          {line(t('settlement.opening'), '', settlement.openingBalance)}
          {line(t('settlement.paymentsNet'), '+', payments.net, payments.count)}
          {category(t('settlement.payoutsCancelled'), '+', payouts.cancelled)}
          {category(t('settlement.payoutsRejectedToWallet'), '+', payouts.rejectedToWallet)}
          {category(t('settlement.payoutsReturnedToWallet'), '+', payouts.returnedToWallet)}
          {category(t('settlement.otherCredits'), '+', settlement.otherCredits)}
          {category(t('settlement.returns'), '−', settlement.returns)}
          {category(t('settlement.refunds'), '−', settlement.refunds)}
          {category(t('settlement.payoutsRequested'), '−', payouts.requested)}
          {category(t('settlement.otherDebits'), '−', settlement.otherDebits)}
          <tr className="border-t border-neutral-200 font-semibold">
            <td className="py-1.5 pr-4">{t('settlement.computedClosing')}</td>
            <td className="w-6 py-1.5 text-right text-neutral-500">=</td>
            <td className="py-1.5 text-right">{money(settlement.computedClosing)}</td>
          </tr>
          {line(t('settlement.closing'), '', settlement.closingBalance)}
          {settlement.ledgerBalance !== null && line(t('settlement.ledgerBalance'), '', settlement.ledgerBalance)}
        </tbody>
      </DataTable>
      <ReportChecks organizationId={organization.id} currency={currency} checks={settlement.checks} />
      <div className="grid gap-4 md:grid-cols-2">
        <dl className="flex flex-col gap-1 text-sm">
          <dt className="text-xs font-medium text-neutral-500">
            {t('settlement.paymentsTitle', { count: payments.count })}
          </dt>
          <dd className="flex justify-between gap-4">
            <span>{t('settlement.gross')}</span>
            {money(payments.gross)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>{t('settlement.fee')}</span>
            {money(payments.fee)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>{t('settlement.vat')}</span>
            {money(payments.vat)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>{t('settlement.withholdings')}</span>
            {money(payments.withholdings)}
          </dd>
          <dd className="flex justify-between gap-4 font-medium">
            <span>{t('settlement.net')}</span>
            {money(payments.net)}
          </dd>
        </dl>
        <dl className="flex flex-col gap-1 text-sm">
          <dt className="text-xs font-medium text-neutral-500">{t('settlement.payoutsTitle')}</dt>
          <dd className="flex justify-between gap-4">
            <span>
              {t('settlement.payoutsRequested')} ({payouts.requested.count})
            </span>
            {money(payouts.requested.amount)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>
              {t('settlement.payoutsPaid')} ({payouts.paid.count})
            </span>
            {money(payouts.paid.amount)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>
              {t('settlement.payoutsRejected')} ({payouts.rejected.count})
            </span>
            {money(payouts.rejected.amount)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>
              {t('settlement.payoutsReturned')} ({payouts.returned.count})
            </span>
            {money(payouts.returned.amount)}
          </dd>
          <dd className="flex justify-between gap-4">
            <span>
              {t('settlement.payoutsCancelled')} ({payouts.cancelled.count})
            </span>
            {money(payouts.cancelled.amount)}
          </dd>
        </dl>
      </div>
      <Alert>
        {t('settlement.releaseHeld', { count: settlement.releaseHolds })} {money(settlement.releaseHeld)}
      </Alert>
    </div>
  )
}

function Operations({
  organization,
  currency,
  operations,
}: {
  organization: Organization
  currency: string
  operations: readonly SettlementOperation[]
}) {
  const { t } = useTranslation()
  const money = (amount: number | null) =>
    amount === null ? null : <Money organizationId={organization.id} amount={amount} currency={currency} />
  const target = (operation: SettlementOperation): string | null => {
    if (operation.operationId === null) return operation.entryId === null ? null : `/entries/${operation.entryId}`
    if (operation.type === 'payment') return `/payments/${operation.operationId}`
    if (operation.type === 'return' || operation.type === 'refund')
      return operation.paymentId === null ? null : `/payments/${operation.paymentId}`
    if (operation.type.startsWith('payout_')) return `/payouts/${operation.operationId}`
    return operation.entryId === null ? null : `/entries/${operation.entryId}`
  }
  return (
    <DataTable label={t('settlement.title')}>
      <thead className="border-y border-neutral-200 text-xs text-neutral-500">
        <tr>
          <th scope="col" className="py-2 pr-4 pl-6 font-medium">
            {t('settlement.columns.recordedAt')}
          </th>
          <th scope="col" className="py-2 pr-4 font-medium">
            {t('settlement.columns.operation')}
          </th>
          <th scope="col" className="py-2 pr-4 text-right font-medium">
            {t('settlement.columns.gross')}
          </th>
          <th scope="col" className="py-2 pr-4 text-right font-medium">
            {t('settlement.columns.charges')}
          </th>
          <th scope="col" className="py-2 pr-6 text-right font-medium">
            {t('settlement.columns.walletEffect')}
          </th>
        </tr>
      </thead>
      <tbody className="divide-y divide-neutral-100">
        {operations.map((operation, index) => {
          const link = target(operation)
          const charges =
            operation.fee === null ? null : (operation.fee ?? 0) + (operation.vat ?? 0) + (operation.withholdings ?? 0)
          return (
            <tr key={`${operation.type}/${operation.operationId ?? ''}/${operation.entryId ?? String(index)}`}>
              <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                <DateTime value={operation.recordedAt} />
              </td>
              <td className="py-2.5 pr-4">
                {link === null ? (
                  t(`settlement.operations.${operation.type}`)
                ) : (
                  <Link to={link} className="font-medium text-accent-700 hover:underline">
                    {t(`settlement.operations.${operation.type}`)}
                  </Link>
                )}
                {operation.creditedTo === 'payouts_to_return' && (
                  <span className="ml-2 text-xs text-neutral-500">{t('settlement.toPayoutsToReturn')}</span>
                )}
              </td>
              <td className="py-2.5 pr-4 text-right">{money(operation.gross ?? operation.payoutAmount)}</td>
              <td className="py-2.5 pr-4 text-right">{money(charges)}</td>
              <td className="py-2.5 pr-6 text-right">{money(operation.walletEffect)}</td>
            </tr>
          )
        })}
      </tbody>
    </DataTable>
  )
}
