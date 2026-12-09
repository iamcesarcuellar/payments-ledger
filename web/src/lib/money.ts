import type { TFunction } from 'i18next'
import type { Currency } from './types'

/**
 * Money in the panel. The API sends integers of each currency's minor unit; the panel turns them into
 * BigInt and only ever adds, subtracts and compares BigInts. Decimal text is built from digits, never
 * from floating point.
 */

/** The largest amount of a line and the largest total of an entry, as the API enforces it. */
export const MAX_AMOUNT = 999_999_999_999_999n

/** Decimal places of the currency's minor unit; two when the currency is not known yet. */
export function minorUnitsOf(currencies: readonly Currency[] | undefined, code: string): number {
  return currencies?.find((currency) => currency.code === code)?.minorUnits ?? 2
}

export function toMinor(value: number | bigint): bigint {
  return typeof value === 'bigint' ? value : BigInt(value)
}

/** An amount in the reader's language with its currency's decimals and code, such as "COP 150,000.50". */
export function formatMoney(
  t: TFunction,
  language: string,
  amount: number | bigint,
  currency: string,
  minorUnits: number,
): string {
  const minor = toMinor(amount)
  const negative = minor < 0n
  const absolute = negative ? -minor : minor
  const scale = 10n ** BigInt(minorUnits)
  const numbers = new Intl.NumberFormat(language)
  const parts = numbers.formatToParts(-1.5)
  const decimal = parts.find((part) => part.type === 'decimal')?.value ?? '.'
  const minus = parts.find((part) => part.type === 'minusSign')?.value ?? '-'
  const whole = numbers.format(absolute / scale)
  const fraction = minorUnits > 0 ? `${decimal}${(absolute % scale).toString().padStart(minorUnits, '0')}` : ''
  return t('money.amount', { currency, amount: `${negative ? minus : ''}${whole}${fraction}` })
}

/**
 * The mark before the decimals in a language: a dot in English ("150000.50"), a comma in Spanish ("150000,50"). What a
 * person types is read with either: neither language writes a thousands separator in an amount typed here.
 */
export function decimalMarkOf(language: string): string {
  return new Intl.NumberFormat(language).formatToParts(1.5).find((part) => part.type === 'decimal')?.value ?? '.'
}

/**
 * Reads what a person typed, in major units with a dot or a comma before the decimals ("150000.50", "150000,50"), as
 * minor units. Anything else, more decimals than the currency has, zero or an amount over the limit is null.
 */
export function parseAmount(text: string, minorUnits: number): bigint | null {
  const match = /^(\d{1,15})(?:[.,](\d+))?$/.exec(text.trim())
  if (match === null) {
    return null
  }
  const whole = match[1] ?? '0'
  const decimals = match[2] ?? ''
  if (decimals.length > minorUnits) {
    return null
  }
  const minor =
    BigInt(whole) * 10n ** BigInt(minorUnits) + (decimals === '' ? 0n : BigInt(decimals.padEnd(minorUnits, '0')))
  return minor > 0n && minor <= MAX_AMOUNT ? minor : null
}

/** Like parseAmount, but zero is an amount too ("0", "0.00", "0,00"): the fixed part or a bound of a tariff may be zero. */
export function parseAmountOrZero(text: string, minorUnits: number): bigint | null {
  const zero = /^0{1,15}(?:[.,](0+))?$/.exec(text.trim())
  if (zero !== null) {
    return (zero[1] ?? '').length <= minorUnits ? 0n : null
  }
  return parseAmount(text, minorUnits)
}

/**
 * An amount as a person types it in a language, in major units with its mark before the decimals ("150000.50" in
 * English, "150000,50" in Spanish): what parseAmount reads.
 */
export function toAmountInput(amount: number | bigint, minorUnits: number, language: string): string {
  const minor = toMinor(amount)
  const negative = minor < 0n
  const absolute = negative ? -minor : minor
  const scale = 10n ** BigInt(minorUnits)
  const mark = decimalMarkOf(language)
  const fraction = minorUnits > 0 ? `${mark}${(absolute % scale).toString().padStart(minorUnits, '0')}` : ''
  return `${negative ? '-' : ''}${(absolute / scale).toString()}${fraction}`
}

/** A BigInt within the API's limits, as the JSON number the API expects. Exact: it never passes 2^53. */
export function toJsonAmount(minor: bigint): number {
  if (minor > MAX_AMOUNT || minor < -MAX_AMOUNT) {
    throw new RangeError('Amount outside the limits of the API')
  }
  return Number(minor)
}
