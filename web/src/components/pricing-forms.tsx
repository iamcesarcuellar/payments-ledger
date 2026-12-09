import { useMutation } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState } from '@/components/ui/states'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { DELAY_UNITS, delayDraft, draftSeconds, type DelayDraft, type DelayUnit } from '@/lib/delays'
import { formatDateTime } from '@/lib/format'
import { useIdempotencyKey } from '@/lib/idempotency'
import { minorUnitsOf, parseAmountOrZero, toAmountInput, toJsonAmount } from '@/lib/money'
import { limitsText, tariffTerms, termsText, TARIFF_CURRENCY, useRefreshPricing } from '@/lib/pricing'
import { useCurrencies, useMembers } from '@/lib/queries'
import { parseRate, rateInput } from '@/lib/rates'
import type { FeeTariff, Organization, ReleaseDelay } from '@/lib/types'

/** How many versions a history shows before it is opened in full. */
const HISTORY_ROWS = 5

/** The version in force, as the first thing a pricing card shows, with the instant it took effect. */
export function InForce({ since, children }: { since: string | null; children: ReactNode }) {
  const { t, i18n } = useTranslation()
  return (
    <div>
      <div className="text-xs text-neutral-500">{t('pricing.inForce')}</div>
      <div className="mt-0.5 text-lg font-semibold text-neutral-900">{children}</div>
      {since !== null && (
        <div className="text-xs text-neutral-500">
          {t('pricing.since', { date: formatDateTime(since, i18n.language) })}
        </div>
      )}
    </div>
  )
}

/** A tariff's terms and its bounds, or the given text when it charges no fee. */
export function TariffValue({
  organizationId,
  tariff,
  none,
}: {
  organizationId: string
  tariff: FeeTariff | null
  none: string
}) {
  const { t, i18n } = useTranslation()
  const currencies = useCurrencies(organizationId)
  const terms = tariffTerms(tariff)
  if (terms === null) {
    return <span>{none}</span>
  }
  const minorUnits = minorUnitsOf(currencies.data?.items, terms.currency)
  const limits = limitsText(t, i18n.language, terms, minorUnits)
  return (
    <span className="tabular-nums">
      {termsText(t, i18n.language, terms, minorUnits)}
      {limits !== null && <span className="block text-xs font-normal text-neutral-500">{limits}</span>}
    </span>
  )
}

interface Version {
  id: string
  effectiveFrom: string
  createdBy: string
}

/** The versions of a setting, newest first: when each took effect, what it said and who saved it. */
export function VersionHistory<T extends Version>({
  organizationId,
  versions,
  currentId,
  value,
  title,
}: {
  organizationId: string
  versions: readonly T[]
  currentId: string | null
  value: (version: T) => ReactNode
  title?: string
}) {
  const { t } = useTranslation()
  const members = useMembers(organizationId)
  const [all, setAll] = useState(false)
  if (versions.length === 0) {
    return null
  }
  const shown = all ? versions : versions.slice(0, HISTORY_ROWS)
  return (
    <div className="flex flex-col gap-2">
      <h3 className="text-sm font-medium text-neutral-800">{title ?? t('pricing.history.title')}</h3>
      <div className="overflow-x-auto">
        <DataTable label={title ?? t('pricing.history.title')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('pricing.history.effectiveFrom')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('pricing.history.value')}
              </th>
              <th scope="col" className="py-2 font-medium">
                {t('pricing.history.by')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {shown.map((version) => (
              <tr key={version.id}>
                <td className="py-2 pr-4 whitespace-nowrap text-neutral-600">
                  <DateTime value={version.effectiveFrom} />
                  {version.id === currentId && (
                    <Badge className="ml-2 border-emerald-200 bg-emerald-50 text-emerald-800">
                      {t('pricing.inForce')}
                    </Badge>
                  )}
                </td>
                <td className="py-2 pr-4">{value(version)}</td>
                <td className="py-2 text-neutral-600">{actorName(t, members.data?.items, version.createdBy)}</td>
              </tr>
            ))}
          </tbody>
        </DataTable>
      </div>
      {versions.length > HISTORY_ROWS && (
        <div>
          <Button variant="ghost" size="sm" onClick={() => setAll((current) => !current)}>
            {all ? t('pricing.history.showFewer') : t('pricing.history.showAll', { count: versions.length })}
          </Button>
        </div>
      )}
    </div>
  )
}

/** The frame of a form that adds a version: its title and its hint above the fields. */
export function VersionForm({
  title,
  hint,
  onSubmit,
  children,
}: {
  title: string
  hint: string
  onSubmit: () => void
  children: ReactNode
}) {
  return (
    <form
      className="flex flex-col gap-4 rounded-md border border-neutral-200 bg-white p-4"
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit()
      }}
    >
      <div>
        <h3 className="text-sm font-semibold text-neutral-900">{title}</h3>
        <p className="mt-0.5 text-xs text-neutral-500">{hint}</p>
      </div>
      {children}
    </form>
  )
}

/** The submit button of a version form and, when the form can be closed, its cancel button. */
export function FormActions({
  ready,
  pending,
  submitLabel,
  onCancel,
}: {
  ready: boolean
  pending: boolean
  submitLabel: string
  onCancel?: () => void
}) {
  const { t } = useTranslation()
  return (
    <div className="flex items-center gap-3">
      <Button type="submit" disabled={!ready || pending}>
        {pending ? t('common.saving') : submitLabel}
      </Button>
      {onCancel !== undefined && (
        <Button variant="ghost" disabled={pending} onClick={onCancel}>
          {t('common.cancel')}
        </Button>
      )}
    </div>
  )
}

/** A checkbox with its label beside it, as tall as the inputs of the row it sits in. */
export function Checkbox({
  id,
  label,
  checked,
  disabled = false,
  onChange,
}: {
  id: string
  label: string
  checked: boolean
  disabled?: boolean
  onChange: (checked: boolean) => void
}) {
  return (
    <label
      htmlFor={id}
      className={cn('flex h-9 items-center gap-2 text-sm text-neutral-800', disabled && 'text-neutral-500')}
    >
      <input
        id={id}
        type="checkbox"
        className="size-4 accent-accent-600"
        checked={checked}
        disabled={disabled}
        onChange={(event) => onChange(event.target.checked)}
      />
      {label}
    </label>
  )
}

interface FeeBody {
  rate: number
  fixedAmount: number
  minimumAmount: number | null
  maximumAmount: number | null
}

/** What a person typed in an amount of a tariff: nothing, or an amount read like parseAmount with zero allowed. */
function readAmount(text: string, minorUnits: number): { empty: boolean; minor: bigint | null } {
  const empty = text.trim() === ''
  return { empty, minor: empty ? null : parseAmountOrZero(text, minorUnits) }
}

/**
 * A new version of a fee tariff, the organization's or a merchant's: a rate of the payment's amount, a fixed
 * amount, and an optional minimum and maximum. It starts from the terms given, so that changing one of them
 * means typing only that one; nothing is sent while a field is not valid or the minimum is above the maximum.
 */
export function FeeTariffForm({
  organization,
  path,
  initial,
  idPrefix,
  title,
  hint,
  onClose,
}: {
  organization: Organization
  path: string
  initial: FeeTariff | null
  idPrefix: string
  title: string
  hint: string
  onClose: () => void
}) {
  const { t, i18n } = useTranslation()
  const currencies = useCurrencies(organization.id)
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const minorUnits = minorUnitsOf(currencies.data?.items, TARIFF_CURRENCY)
  const terms = tariffTerms(initial)
  const startText = (amount: number | null | undefined) =>
    amount === null || amount === undefined ? '' : toAmountInput(amount, minorUnits, i18n.language)
  const [rate, setRate] = useState(terms === null ? '' : rateInput(terms.rate, i18n.language))
  const [fixed, setFixed] = useState(startText(terms?.fixedAmount))
  const [minimum, setMinimum] = useState(startText(terms?.minimumAmount))
  const [maximum, setMaximum] = useState(startText(terms?.maximumAmount))

  const rateValue = parseRate(rate)
  const fixedValue = fixed.trim() === '' ? 0n : parseAmountOrZero(fixed, minorUnits)
  const lower = readAmount(minimum, minorUnits)
  const upper = readAmount(maximum, minorUnits)
  const rateInvalid = rate.trim() !== '' && rateValue === null
  const fixedInvalid = fixedValue === null
  const lowerInvalid = !lower.empty && lower.minor === null
  const upperInvalid = !upper.empty && upper.minor === null
  const crossed = lower.minor !== null && upper.minor !== null && lower.minor > upper.minor
  const ready = rateValue !== null && fixedValue !== null && !lowerInvalid && !upperInvalid && !crossed

  const save = useMutation({
    mutationFn: (body: FeeBody) =>
      api<FeeTariff>(path, { method: 'POST', body, organizationId: organization.id, idempotencyKey: keyFor(body) }),
    onSuccess: async () => {
      renew()
      await refresh()
      onClose()
    },
  })

  const submit = () => {
    if (!ready || rateValue === null || fixedValue === null) return
    save.mutate({
      rate: rateValue,
      fixedAmount: toJsonAmount(fixedValue),
      minimumAmount: lower.minor === null ? null : toJsonAmount(lower.minor),
      maximumAmount: upper.minor === null ? null : toJsonAmount(upper.minor),
    })
  }

  const amountInput = (id: string, value: string, invalid: boolean, onChange: (value: string) => void) => (
    <Input
      id={id}
      inputMode="decimal"
      autoComplete="off"
      placeholder={t('tariffForm.amountPlaceholder')}
      aria-invalid={invalid}
      className={cn('text-right tabular-nums', invalid && 'border-red-400')}
      value={value}
      onChange={(event) => onChange(event.target.value)}
    />
  )

  return (
    <VersionForm title={title} hint={hint} onSubmit={submit}>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={t('tariffForm.rate')} htmlFor={`${idPrefix}Rate`} hint={t('tariffForm.rateHint')}>
          <Input
            id={`${idPrefix}Rate`}
            inputMode="decimal"
            autoComplete="off"
            required
            placeholder={t('tariffForm.ratePlaceholder')}
            aria-invalid={rateInvalid}
            className={cn('text-right tabular-nums', rateInvalid && 'border-red-400')}
            value={rate}
            onChange={(event) => setRate(event.target.value)}
          />
        </Field>
        <Field
          label={t('tariffForm.fixedAmount', { currency: TARIFF_CURRENCY })}
          htmlFor={`${idPrefix}Fixed`}
          hint={t('tariffForm.fixedAmountHint')}
        >
          {amountInput(`${idPrefix}Fixed`, fixed, fixedInvalid, setFixed)}
        </Field>
        <Field
          label={t('tariffForm.minimumAmount', { currency: TARIFF_CURRENCY })}
          htmlFor={`${idPrefix}Minimum`}
          hint={t('tariffForm.limitHint')}
        >
          {amountInput(`${idPrefix}Minimum`, minimum, lowerInvalid || crossed, setMinimum)}
        </Field>
        <Field
          label={t('tariffForm.maximumAmount', { currency: TARIFF_CURRENCY })}
          htmlFor={`${idPrefix}Maximum`}
          hint={t('tariffForm.limitHint')}
        >
          {amountInput(`${idPrefix}Maximum`, maximum, upperInvalid || crossed, setMaximum)}
        </Field>
      </div>
      {crossed && <p className="text-xs text-red-700">{t('tariffForm.limitsCrossed')}</p>}
      {save.isError && <ErrorState of={save} />}
      <FormActions ready={ready} pending={save.isPending} submitLabel={t('tariffForm.submit')} onCancel={onClose} />
    </VersionForm>
  )
}

/**
 * A new version of a release delay, the organization's default or a merchant's exception: available at once,
 * or a whole number of minutes, hours or days, from 1 minute to 30 days in all.
 */
export function ReleaseDelayForm({
  organization,
  path,
  initialSeconds,
  idPrefix,
  title,
  hint,
  submitLabel,
  onClose,
}: {
  organization: Organization
  path: string
  initialSeconds: number
  idPrefix: string
  title: string
  hint: string
  submitLabel: string
  onClose: () => void
}) {
  const { t } = useTranslation()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [draft, setDraft] = useState<DelayDraft>(() => delayDraft(initialSeconds))
  const seconds = draftSeconds(draft)
  const invalid = !draft.atOnce && draft.value.trim() !== '' && seconds === null

  const save = useMutation({
    mutationFn: (body: { delaySeconds: number }) =>
      api<ReleaseDelay>(path, { method: 'POST', body, organizationId: organization.id, idempotencyKey: keyFor(body) }),
    onSuccess: async () => {
      renew()
      await refresh()
      onClose()
    },
  })

  return (
    <VersionForm
      title={title}
      hint={hint}
      onSubmit={() => {
        if (seconds !== null) save.mutate({ delaySeconds: seconds })
      }}
    >
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-28">
          <Field label={t('delayForm.length')} htmlFor={`${idPrefix}Length`}>
            <Input
              id={`${idPrefix}Length`}
              type="number"
              min={1}
              step={1}
              inputMode="numeric"
              disabled={draft.atOnce}
              aria-invalid={invalid}
              className={cn('text-right tabular-nums', invalid && 'border-red-400')}
              value={draft.value}
              onChange={(event) => {
                const value = event.target.value
                setDraft((current) => ({ ...current, value }))
              }}
            />
          </Field>
        </div>
        <div className="w-36">
          <Field label={t('delayForm.unit')} htmlFor={`${idPrefix}Unit`}>
            <Select
              id={`${idPrefix}Unit`}
              disabled={draft.atOnce}
              value={draft.unit}
              onChange={(event) => {
                const unit = event.target.value as DelayUnit
                setDraft((current) => ({ ...current, unit }))
              }}
            >
              {DELAY_UNITS.map((unit) => (
                <option key={unit} value={unit}>
                  {t(`delayForm.units.${unit}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        <Checkbox
          id={`${idPrefix}AtOnce`}
          label={t('delayForm.atOnce')}
          checked={draft.atOnce}
          onChange={(atOnce) => setDraft((current) => ({ ...current, atOnce }))}
        />
      </div>
      <p className={cn('text-xs', invalid ? 'text-red-700' : 'text-neutral-500')}>{t('delayForm.hint')}</p>
      {save.isError && <ErrorState of={save} />}
      <FormActions ready={seconds !== null} pending={save.isPending} submitLabel={submitLabel} onCancel={onClose} />
    </VersionForm>
  )
}
