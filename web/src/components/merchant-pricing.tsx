import { useMutation } from '@tanstack/react-query'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { Plus, Printer } from 'lucide-react'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { DetailList } from '@/components/detail-list'
import { Money } from '@/components/money'
import { FeeTariffForm, ReleaseDelayForm, TariffValue, VersionHistory } from '@/components/pricing-forms'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { formatDelay } from '@/lib/delays'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { currentTaxYear, isMissingData, useRefreshPricing } from '@/lib/pricing'
import { problemMessage } from '@/lib/problems'
import { useMerchantPricing, useWithholdingSummary } from '@/lib/queries'
import { formatRate } from '@/lib/rates'
import type { FeeTariff, MerchantPricing, Organization, ReleaseDelay, Wallet, WithholdingSummary } from '@/lib/types'

/** How many taxable years the summary offers: the current one and the three before it. */
const SUMMARY_YEARS = 4

/**
 * What a merchant's incoming payments pay and when their net becomes available: what applies now and where it
 * comes from, the merchant's exceptions with their history, and for those who manage pricing a new exception or
 * its removal, which sends the merchant back to the organization's default.
 */
export function MerchantPricingCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t } = useTranslation()
  const pricing = useMerchantPricing(organization.id, wallet.id)
  const canManage = organization.permissions.includes('pricing.manage')

  return (
    <Card>
      <CardHeader title={t('merchantPricing.title')} description={t('merchantPricing.hint')} />
      <CardBody className="flex flex-col gap-8">
        {pricing.isPending && <LoadingState />}
        {pricing.isError && <ErrorState of={pricing} />}
        {pricing.isSuccess && (
          <>
            <MerchantFee organization={organization} wallet={wallet} fee={pricing.data.fee} canManage={canManage} />
            <MerchantRelease
              organization={organization}
              wallet={wallet}
              release={pricing.data.release}
              canManage={canManage}
            />
          </>
        )}
      </CardBody>
    </Card>
  )
}

function MerchantFee({
  organization,
  wallet,
  fee,
  canManage,
}: {
  organization: Organization
  wallet: Wallet
  fee: MerchantPricing['fee']
  canManage: boolean
}) {
  const { t } = useTranslation()
  const headingId = useId()
  const confirm = useConfirm()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [editing, setEditing] = useState(false)
  const exception = fee.exception.current
  const inForce = exception !== null && exception.enabled
  const path = `/wallets/${encodeURIComponent(wallet.id)}/pricing/fee`

  const remove = useMutation({
    mutationFn: () => {
      const body = { enabled: false }
      return api<FeeTariff>(path, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: async () => {
      renew()
      await refresh()
    },
  })

  return (
    <section aria-labelledby={headingId} className="flex flex-col gap-4">
      <h3 id={headingId} className="text-sm font-semibold text-neutral-900">
        {t('merchantPricing.fee.title')}
      </h3>
      <DetailList
        items={[
          {
            label: t('merchantPricing.appliesNow'),
            value: (
              <TariffValue organizationId={organization.id} tariff={fee.effective.tariff} none={t('tariffs.none')} />
            ),
          },
          { label: t('merchantPricing.setBy'), value: t(`pricingSources.${fee.effective.source}`) },
        ]}
      />
      {canManage && !editing && (
        <div className="flex flex-wrap gap-3">
          <Button variant="secondary" size="sm" onClick={() => setEditing(true)}>
            <Plus className="size-4" aria-hidden />
            {inForce ? t('merchantPricing.fee.change') : t('merchantPricing.fee.set')}
          </Button>
          {inForce && (
            <Button
              variant="ghost"
              size="sm"
              disabled={remove.isPending}
              onClick={handler(async () => {
                if (await confirm(t('merchantPricing.fee.removeConfirm'))) {
                  remove.mutate()
                }
              })}
            >
              {remove.isPending ? t('merchantPricing.removing') : t('merchantPricing.fee.remove')}
            </Button>
          )}
        </div>
      )}
      {remove.isError && <ErrorState of={remove} />}
      {canManage && editing && (
        <FeeTariffForm
          organization={organization}
          path={path}
          initial={fee.effective.tariff}
          idPrefix="merchantFee"
          title={t('merchantPricing.fee.formTitle')}
          hint={t('merchantPricing.formHint')}
          onClose={() => setEditing(false)}
        />
      )}
      <VersionHistory
        organizationId={organization.id}
        versions={fee.exception.versions}
        currentId={exception?.id ?? null}
        title={t('merchantPricing.exceptionHistory')}
        value={(version) => (
          <TariffValue organizationId={organization.id} tariff={version} none={t('merchantPricing.backToDefault')} />
        )}
      />
    </section>
  )
}

function MerchantRelease({
  organization,
  wallet,
  release,
  canManage,
}: {
  organization: Organization
  wallet: Wallet
  release: MerchantPricing['release']
  canManage: boolean
}) {
  const { t, i18n } = useTranslation()
  const headingId = useId()
  const confirm = useConfirm()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [editing, setEditing] = useState(false)
  const exception = release.exception.current
  const inForce = exception !== null && exception.enabled
  const path = `/wallets/${encodeURIComponent(wallet.id)}/pricing/release`
  const delayText = (delay: ReleaseDelay | null) => formatDelay(t, i18n.language, delay?.delaySeconds ?? 0)

  const remove = useMutation({
    mutationFn: () => {
      const body = { enabled: false }
      return api<ReleaseDelay>(path, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: async () => {
      renew()
      await refresh()
    },
  })

  return (
    <section aria-labelledby={headingId} className="flex flex-col gap-4">
      <h3 id={headingId} className="text-sm font-semibold text-neutral-900">
        {t('merchantPricing.release.title')}
      </h3>
      <DetailList
        items={[
          { label: t('merchantPricing.appliesNow'), value: delayText(release.effective.delay) },
          { label: t('merchantPricing.setBy'), value: t(`pricingSources.${release.effective.source}`) },
        ]}
      />
      {canManage && !editing && (
        <div className="flex flex-wrap gap-3">
          <Button variant="secondary" size="sm" onClick={() => setEditing(true)}>
            <Plus className="size-4" aria-hidden />
            {inForce ? t('merchantPricing.release.change') : t('merchantPricing.release.set')}
          </Button>
          {inForce && (
            <Button
              variant="ghost"
              size="sm"
              disabled={remove.isPending}
              onClick={handler(async () => {
                if (await confirm(t('merchantPricing.release.removeConfirm'))) {
                  remove.mutate()
                }
              })}
            >
              {remove.isPending ? t('merchantPricing.removing') : t('merchantPricing.release.remove')}
            </Button>
          )}
        </div>
      )}
      {remove.isError && <ErrorState of={remove} />}
      {canManage && editing && (
        <ReleaseDelayForm
          organization={organization}
          path={path}
          initialSeconds={release.effective.delay?.delaySeconds ?? 0}
          idPrefix="merchantRelease"
          title={t('merchantPricing.release.formTitle')}
          hint={t('merchantPricing.formHint')}
          submitLabel={t('merchantPricing.release.submit')}
          onClose={() => setEditing(false)}
        />
      )}
      <VersionHistory
        organizationId={organization.id}
        versions={release.exception.versions}
        currentId={exception?.id ?? null}
        title={t('merchantPricing.exceptionHistory')}
        value={(version) => (version.enabled ? delayText(version) : t('merchantPricing.backToDefault'))}
      />
    </section>
  )
}

/**
 * What was withheld from a merchant's payments in a taxable year, by rule, with a link to its print view. A
 * merchant without a document, or an organization without the withholding agent's details, reads as information.
 */
export function WithholdingSummaryCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t } = useTranslation()
  const [thisYear] = useState(currentTaxYear)
  const [year, setYear] = useState(thisYear)
  const summary = useWithholdingSummary(organization.id, wallet.id, year)
  const years = Array.from({ length: SUMMARY_YEARS }, (_, index) => thisYear - index)

  return (
    <Card>
      <CardHeader title={t('withholdingSummary.title')} description={t('withholdingSummary.hint')} />
      <CardBody className="flex flex-col gap-4">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div className="w-40">
            <Field label={t('withholdingSummary.year')} htmlFor="withholdingYear">
              <Select id="withholdingYear" value={year} onChange={(event) => setYear(Number(event.target.value))}>
                {years.map((option) => (
                  <option key={option} value={option}>
                    {option}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          {summary.isSuccess && (
            <Link
              to={`/reports/withholding-summary?walletId=${encodeURIComponent(wallet.id)}&year=${year}`}
              className="inline-flex items-center gap-1.5 pb-2 text-sm font-medium text-accent-700 hover:underline"
            >
              <Printer className="size-4" aria-hidden />
              {t('withholdingSummary.printView')}
            </Link>
          )}
        </div>
        {summary.isPending && <LoadingState />}
        {summary.isError && (
          <Alert tone={isMissingData(summary.error) ? 'info' : 'error'}>{problemMessage(t, summary.error)}</Alert>
        )}
        {summary.isSuccess && <WithholdingLines organizationId={organization.id} summary={summary.data} />}
      </CardBody>
    </Card>
  )
}

/** The lines of a withholding summary, one per rule as it was applied, and its totals, which count each payment once. */
export function WithholdingLines({ organizationId, summary }: { organizationId: string; summary: WithholdingSummary }) {
  const { t, i18n } = useTranslation()
  const count = (value: number) => new Intl.NumberFormat(i18n.language).format(value)

  if (summary.lines.length === 0) {
    return <p className="text-sm text-neutral-600">{t('withholdingSummary.empty', { year: summary.year })}</p>
  }
  return (
    <div className="flex flex-col gap-2">
      <div className="overflow-x-auto">
        <DataTable label={t('withholdingSummary.title')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('withholdingSummary.columns.tax')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('withholdingSummary.columns.concept')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('withholdingSummary.columns.rate')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('withholdingSummary.columns.payments')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('withholdingSummary.columns.base')}
              </th>
              <th scope="col" className="py-2 text-right font-medium">
                {t('withholdingSummary.columns.withheld')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {summary.lines.map((line, index) => (
              <tr key={`${line.ruleId}/${index}`}>
                <td className="py-2.5 pr-4 whitespace-nowrap">{t(`withholdingTaxes.${line.tax}`)}</td>
                <td className="py-2.5 pr-4">{t(`paymentConcepts.${line.concept}`)}</td>
                <td className="py-2.5 pr-4 text-right whitespace-nowrap tabular-nums">
                  {formatRate(t, i18n.language, line.rate)}
                </td>
                <td className="py-2.5 pr-4 text-right tabular-nums">{count(line.payments)}</td>
                <td className="py-2.5 pr-4 text-right">
                  <Money organizationId={organizationId} amount={line.base} currency={summary.currency} />
                </td>
                <td className="py-2.5 text-right">
                  <Money organizationId={organizationId} amount={line.withheld} currency={summary.currency} />
                </td>
              </tr>
            ))}
          </tbody>
          <tfoot className="border-t border-neutral-200 font-medium">
            <tr>
              <th scope="row" colSpan={3} className="py-2.5 pr-4 text-left">
                {t('withholdingSummary.total')}
              </th>
              <td className="py-2.5 pr-4 text-right tabular-nums">{count(summary.payments)}</td>
              <td className="py-2.5 pr-4 text-right">
                <Money organizationId={organizationId} amount={summary.totalBase} currency={summary.currency} />
              </td>
              <td className="py-2.5 text-right">
                <Money organizationId={organizationId} amount={summary.totalWithheld} currency={summary.currency} />
              </td>
            </tr>
          </tfoot>
        </DataTable>
      </div>
      <p className="text-xs text-neutral-500">{t('withholdingSummary.totalsHint')}</p>
    </div>
  )
}
