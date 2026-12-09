import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import {
  formatMoney,
  MAX_AMOUNT,
  minorUnitsOf,
  parseAmount,
  parseAmountOrZero,
  toAmountInput,
  toJsonAmount,
} from './money'

const t = i18n.t.bind(i18n)

describe('amounts in minor units, never in floating point', () => {
  it('reads what a person typed as minor units, with a dot or a comma before the decimals', () => {
    expect(parseAmount('150000.50', 2)).toBe(15_000_050n)
    expect(parseAmount('150000,50', 2)).toBe(15_000_050n)
    expect(parseAmount('150000', 2)).toBe(15_000_000n)
    expect(parseAmount('0.01', 2)).toBe(1n)
    expect(parseAmount('0,01', 2)).toBe(1n)
    expect(parseAmount('  12.3 ', 2)).toBe(1_230n)
    expect(parseAmount('7', 0)).toBe(7n)
  })

  it('refuses separators, signs, zero, more decimals than the currency has, and amounts over the limit', () => {
    const refused = ['1,000.00', '1.000,00', '-5', '+5', '0', '0.00', '0,00', '1.', '1,', '.5', ',5', '1.234', '1,234']
    for (const text of [...refused, 'abc', '', '1e5', '0x10']) {
      expect(parseAmount(text, 2), text).toBeNull()
    }
    expect(parseAmount('9999999999999.99', 2)).toBe(MAX_AMOUNT)
    expect(parseAmount('10000000000000.00', 2)).toBeNull()
  })

  it('keeps every digit of the largest amount, where a floating point would lose them', () => {
    expect(parseAmount('9999999999999.99', 2)).toBe(999_999_999_999_999n)
    expect(toJsonAmount(999_999_999_999_999n)).toBe(999_999_999_999_999)
    expect(() => toJsonAmount(MAX_AMOUNT + 1n)).toThrow(RangeError)
    expect(() => toJsonAmount(-MAX_AMOUNT - 1n)).toThrow(RangeError)
  })

  it('takes zero where a zero is an amount, and nothing else that parseAmount refuses', () => {
    expect(parseAmountOrZero('0', 2)).toBe(0n)
    expect(parseAmountOrZero('0.00', 2)).toBe(0n)
    expect(parseAmountOrZero('0,00', 2)).toBe(0n)
    expect(parseAmountOrZero('0.000', 2)).toBeNull()
    expect(parseAmountOrZero('12.50', 2)).toBe(1_250n)
    expect(parseAmountOrZero('-1', 2)).toBeNull()
  })

  it('writes an amount back as a person types it in each language, which reads back to the same amount', () => {
    for (const language of ['en', 'es-CO']) {
      for (const minor of [1n, 99n, 100n, 15_000_050n, MAX_AMOUNT]) {
        const text = toAmountInput(minor, 2, language)
        expect(parseAmount(text, 2), text).toBe(minor)
      }
    }
    expect(toAmountInput(15_000_050n, 2, 'en')).toBe('150000.50')
    expect(toAmountInput(15_000_050n, 2, 'es-CO')).toBe('150000,50')
    expect(toAmountInput(-250n, 2, 'en')).toBe('-2.50')
    expect(toAmountInput(5n, 0, 'es-CO')).toBe('5')
  })

  it('formats an amount with its currency and its decimals, in the reader’s language', () => {
    expect(formatMoney(t, 'en', 15_000_050n, 'COP', 2)).toBe('COP 150,000.50')
    expect(formatMoney(t, 'en', -1_500, 'USD', 2)).toBe('USD -15.00')
    expect(formatMoney(t, 'en', 0, 'COP', 2)).toBe('COP 0.00')
    expect(formatMoney(t, 'en', 999_999_999_999_999n, 'COP', 2)).toBe('COP 9,999,999,999,999.99')
    expect(formatMoney(t, 'en', 7, 'XYZ', 0)).toBe('XYZ 7')
    // In Spanish, as it is written in Colombia: a dot between thousands, also of four digits, and a comma before decimals.
    const es = i18n.getFixedT('es')
    expect(formatMoney(es, 'es-CO', 15_000_050n, 'COP', 2)).toBe('COP 150.000,50')
    expect(formatMoney(es, 'es-CO', 123_400n, 'COP', 2)).toBe('COP 1.234,00')
    expect(formatMoney(es, 'es-CO', -1_500, 'USD', 2)).toBe('USD -15,00')
    expect(formatMoney(es, 'es-CO', 999_999_999_999_999n, 'COP', 2)).toBe('COP 9.999.999.999.999,99')
  })

  it('takes the decimals of each currency from the API, and two while they are not known', () => {
    const currencies = [
      { code: 'COP', minorUnits: 2 },
      { code: 'JPY', minorUnits: 0 },
    ]
    expect(minorUnitsOf(currencies, 'JPY')).toBe(0)
    expect(minorUnitsOf(currencies, 'COP')).toBe(2)
    expect(minorUnitsOf(undefined, 'COP')).toBe(2)
    expect(minorUnitsOf(currencies, 'USD')).toBe(2)
  })
})
