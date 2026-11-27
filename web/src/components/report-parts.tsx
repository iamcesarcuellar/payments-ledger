import { useMutation } from '@tanstack/react-query'
import { CircleCheck, CircleX, Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Money } from '@/components/money'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { downloadFile } from '@/lib/api'
import { problemMessage } from '@/lib/problems'
import type { ReportPeriod } from '@/lib/queries'
import type { ReportCheck } from '@/lib/types'

/** A day of the reader's calendar as a date input holds it (YYYY-MM-DD). */
export function calendarDay(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${String(date.getFullYear())}-${month}-${day}`
}

/** The reader's current month so far: from its first day, until now. */
export function thisMonthPeriod(): ReportPeriod {
  const today = new Date()
  return { from: calendarDay(new Date(today.getFullYear(), today.getMonth(), 1)), to: '' }
}

/** Whether a period can be asked for: a start, and an end (when given) not before it. */
export function isValidPeriod(period: ReportPeriod): boolean {
  return period.from !== '' && (period.to === '' || period.from <= period.to)
}

/** The period of a report: its first day, and its last day (inclusive) or nothing to run until now. */
export function PeriodPicker({ id, period, onChange }: { id: string; period: ReportPeriod; onChange: (period: ReportPeriod) => void }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap items-end gap-3">
      <div className="w-44">
        <Field label={t('reports.period.from')} htmlFor={`${id}From`}>
          <Input
            id={`${id}From`}
            type="date"
            value={period.from}
            max={period.to || undefined}
            onChange={(event) => onChange({ ...period, from: event.target.value })}
          />
        </Field>
      </div>
      <div className="w-44">
        <Field label={t('reports.period.to')} htmlFor={`${id}To`} hint={t('reports.period.toHint')}>
          <Input
            id={`${id}To`}
            type="date"
            value={period.to}
            min={period.from || undefined}
            onChange={(event) => onChange({ ...period, to: event.target.value })}
          />
        </Field>
      </div>
      <Button variant="ghost" onClick={() => onChange(thisMonthPeriod())}>
        {t('reports.period.thisMonth')}
      </Button>
    </div>
  )
}

/** Checks whose two sides are counts, not amounts. */
const COUNT_CHECKS = new Set(['closing_balances_equal_ledger_balances', 'payment_charges_as_recorded'])

/**
 * A report's equalities, each with both of its sides in numbers and whether it holds. One that does not hold is shown as
 * such, never hidden: it would be a defect of the product.
 */
export function ReportChecks({ organizationId, currency, checks }: { organizationId: string; currency: string; checks: readonly ReportCheck[] }) {
  const { t } = useTranslation()
  return (
    <ul className="flex flex-col gap-2">
      {checks.map((check) => {
        const side = (value: number) =>
          COUNT_CHECKS.has(check.name) ? (
            <span className="tabular-nums">{value}</span>
          ) : (
            <Money organizationId={organizationId} amount={value} currency={currency} />
          )
        return (
          <li key={check.name} className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm">
            {check.holds ? (
              <CircleCheck className="size-4 shrink-0 text-emerald-700" aria-hidden />
            ) : (
              <CircleX className="size-4 shrink-0 text-red-700" aria-hidden />
            )}
            <span className="text-neutral-800">{t(`reportChecks.${check.name}`)}</span>
            <span className="text-neutral-600">
              {side(check.left)} {check.holds ? '=' : '≠'} {side(check.right)}
            </span>
            <span className={check.holds ? 'text-xs text-emerald-800' : 'text-xs font-medium text-red-800'}>
              {check.holds ? t('reports.checkHolds') : t('reports.checkFails')}
            </span>
          </li>
        )
      })}
    </ul>
  )
}

/** Downloads a report as CSV, with the session and the organization's header, under the name the API gives it. */
export function CsvDownloadButton({ organizationId, path, fallbackName, disabled }: { organizationId: string; path: string; fallbackName: string; disabled?: boolean }) {
  const { t } = useTranslation()
  const download = useMutation({ mutationFn: () => downloadFile(path, { organizationId, fallbackName }) })
  return (
    <div className="flex flex-col gap-1">
      <Button variant="secondary" disabled={disabled === true || download.isPending} onClick={() => download.mutate()}>
        <Download className="size-4" aria-hidden />
        {download.isPending ? t('reports.downloading') : t('reports.downloadCsv')}
      </Button>
      {download.isError && <Alert tone="error">{problemMessage(t, download.error)}</Alert>}
    </div>
  )
}
