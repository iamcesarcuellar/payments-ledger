import { useQueryClient } from '@tanstack/react-query'
import type { TFunction } from 'i18next'
import { ApiError } from './api'
import { formatMoney } from './money'
import { queryKeys } from './queries'
import { formatRate } from './rates'
import type { FeeTariff } from './types'

/** Tariffs are in pesos: the instant-payment rail moves COP only. */
export const TARIFF_CURRENCY = 'COP'

/** The terms of a tariff that charges a fee. */
export interface TariffTerms {
  rate: number
  fixedAmount: number
  minimumAmount: number | null
  maximumAmount: number | null
  currency: string
}

/** The bounds a fee is kept within, when they are set. */
export interface TariffLimits {
  minimumAmount: number | null
  maximumAmount: number | null
  currency: string
}

/** The terms of a version of a tariff, or null when it charges no fee: no version, or one that ends the tariff. */
export function tariffTerms(tariff: FeeTariff | null): TariffTerms | null {
  if (tariff === null || !tariff.enabled || tariff.rate === null || tariff.fixedAmount === null) {
    return null
  }
  return {
    rate: tariff.rate,
    fixedAmount: tariff.fixedAmount,
    minimumAmount: tariff.minimumAmount,
    maximumAmount: tariff.maximumAmount,
    currency: tariff.currency,
  }
}

/** What a tariff charges each payment, such as "1.2 % + COP 300.00 per payment". */
export function termsText(t: TFunction, language: string, terms: TariffTerms, minorUnits: number): string {
  const rate = formatRate(t, language, terms.rate)
  const fixed = formatMoney(t, language, terms.fixedAmount, terms.currency, minorUnits)
  if (terms.fixedAmount === 0) {
    return t('tariffs.rateOnly', { rate })
  }
  return terms.rate === 0 ? t('tariffs.fixedOnly', { fixed }) : t('tariffs.rateAndFixed', { rate, fixed })
}

/** The bounds of a fee, such as "Minimum COP 500.00 · maximum COP 20,000.00"; null when it has none. */
export function limitsText(t: TFunction, language: string, limits: TariffLimits, minorUnits: number): string | null {
  const money = (amount: number) => formatMoney(t, language, amount, limits.currency, minorUnits)
  if (limits.minimumAmount !== null && limits.maximumAmount !== null) {
    return t('tariffs.minimumAndMaximum', {
      minimum: money(limits.minimumAmount),
      maximum: money(limits.maximumAmount),
    })
  }
  if (limits.minimumAmount !== null) {
    return t('tariffs.minimum', { minimum: money(limits.minimumAmount) })
  }
  if (limits.maximumAmount !== null) {
    return t('tariffs.maximum', { maximum: money(limits.maximumAmount) })
  }
  return null
}

/** What a pricing change touches: the organization's pricing and every merchant's, which may follow it. */
export function useRefreshPricing(organizationId: string) {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: queryKeys.pricing(organizationId) })
}

/** Problems that say data is still missing rather than that something failed; they read as information. */
const MISSING_DATA: readonly string[] = ['merchant-document-required', 'withholding-agent-required']

export function isMissingData(error: unknown): boolean {
  return error instanceof ApiError && MISSING_DATA.includes(error.code)
}

/** The current year in Colombia, where withholding summaries count their years. */
export function currentTaxYear(): number {
  const year = new Intl.DateTimeFormat('en-US', { timeZone: 'America/Bogota', year: 'numeric' })
    .formatToParts(new Date())
    .find((part) => part.type === 'year')?.value
  return year === undefined ? new Date().getFullYear() : Number.parseInt(year, 10)
}
