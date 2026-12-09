import type { TFunction } from 'i18next'
import { decimalMarkOf } from './money'

/**
 * Rates in the panel. The API sends them as integers in thousandths of a percent: 1200 is 1.2 %, 19000 is 19 %
 * and 100000 is 100 %. Like money, their text is built from digits and never from floating point.
 */

/** The largest rate: 100 %. */
export const MAX_RATE = 100_000

const THOUSANDTHS = 1000n

/** The whole percent of a rate and its decimals, without the trailing zeros of the fraction. */
function split(rate: number): { whole: bigint; fraction: string } {
  const value = BigInt(rate)
  return {
    whole: value / THOUSANDTHS,
    fraction: (value % THOUSANDTHS).toString().padStart(3, '0').replace(/0+$/, ''),
  }
}

/** A rate in the reader's language, such as "1.2 %", "19 %" or "0.9 %". */
export function formatRate(t: TFunction, language: string, rate: number): string {
  const numbers = new Intl.NumberFormat(language)
  const decimal = numbers.formatToParts(1.5).find((part) => part.type === 'decimal')?.value ?? '.'
  const { whole, fraction } = split(rate)
  return t('rates.percent', { rate: `${numbers.format(whole)}${fraction === '' ? '' : `${decimal}${fraction}`}` })
}

/**
 * A rate as a person types it in a language, with its mark before the decimals ("1.2" in English, "1,2" in Spanish,
 * "19"): what parseRate reads back.
 */
export function rateInput(rate: number, language: string): string {
  const { whole, fraction } = split(rate)
  return fraction === '' ? whole.toString() : `${whole.toString()}${decimalMarkOf(language)}${fraction}`
}

/**
 * Reads a percentage typed with a dot or a comma before up to three decimals ("1.2", "1,2", "19", "0.900") as
 * thousandths of a percent, from 0 % to 100 %. Anything else is null.
 */
export function parseRate(text: string): number | null {
  const match = /^(\d{1,3})(?:[.,](\d{1,3}))?$/.exec(text.trim())
  if (match === null) {
    return null
  }
  const value = BigInt(match[1] ?? '0') * THOUSANDTHS + BigInt((match[2] ?? '').padEnd(3, '0'))
  return value <= BigInt(MAX_RATE) ? Number(value) : null
}
