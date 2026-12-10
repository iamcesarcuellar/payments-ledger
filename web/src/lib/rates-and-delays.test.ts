import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { availabilityText, delayDraft, draftSeconds, formatDelay, MAX_DELAY, MIN_DELAY } from './delays'
import { formatRate, MAX_RATE, parseRate, rateInput } from './rates'

const t = i18n.t.bind(i18n)

describe('rates in thousandths of a percent', () => {
  it('reads a percentage with up to three decimals as an integer, from 0 % to 100 %', () => {
    expect(parseRate('1.2')).toBe(1_200)
    expect(parseRate('1,2')).toBe(1_200)
    expect(parseRate('19')).toBe(19_000)
    expect(parseRate('0.900')).toBe(900)
    expect(parseRate('0.001')).toBe(1)
    expect(parseRate('100')).toBe(MAX_RATE)
    expect(parseRate('0')).toBe(0)
  })

  it('refuses more than three decimals, more than 100 %, signs and separators', () => {
    for (const text of ['1.2345', '1,2345', '100.001', '101', '-1', '1.000,5', '', '.5', ',5', '1.', '1,']) {
      expect(parseRate(text), text).toBeNull()
    }
  })

  it('writes a rate back as it is typed, and formats it without trailing zeros', () => {
    expect(rateInput(1_200, 'en')).toBe('1.2')
    expect(rateInput(1_200, 'es-CO')).toBe('1,2')
    expect(rateInput(19_000, 'es-CO')).toBe('19')
    expect(rateInput(1, 'en')).toBe('0.001')
    expect(formatRate(t, 'en', 1_200)).toBe('1.2 %')
    expect(formatRate(t, 'en', 19_000)).toBe('19 %')
    expect(formatRate(t, 'en', 100_000)).toBe('100 %')
  })
})

describe('release delays in whole seconds', () => {
  it('reads in the largest unit that divides the delay, and at once for zero', () => {
    expect(formatDelay(t, 'en', 0)).toBe('Available at once')
    expect(formatDelay(t, 'en', 86_400)).toBe('1 day')
    expect(formatDelay(t, 'en', 172_800)).toBe('2 days')
    expect(formatDelay(t, 'en', 5_400)).toBe('90 minutes')
  })

  it('turns a draft into seconds within one minute and thirty days, and back', () => {
    expect(draftSeconds({ atOnce: true, value: '', unit: 'days' })).toBe(0)
    expect(draftSeconds({ atOnce: false, value: '1', unit: 'minutes' })).toBe(MIN_DELAY)
    expect(draftSeconds({ atOnce: false, value: '30', unit: 'days' })).toBe(MAX_DELAY)
    expect(draftSeconds({ atOnce: false, value: '31', unit: 'days' })).toBeNull()
    expect(draftSeconds({ atOnce: false, value: '0', unit: 'hours' })).toBeNull()
    expect(draftSeconds({ atOnce: false, value: '1.5', unit: 'hours' })).toBeNull()
    expect(delayDraft(7_200)).toEqual({ atOnce: false, value: '2', unit: 'hours' })
    expect(delayDraft(0)).toEqual({ atOnce: true, value: '', unit: 'days' })
    expect(draftSeconds(delayDraft(5_400))).toBe(5_400)
  })

  it('says when the net of a payment is available, and that it is not once a return took it back', () => {
    const credited = { releaseDelaySeconds: 172_800, undoneAt: null }
    expect(availabilityText(t, 'en', { releaseDelaySeconds: 0, undoneAt: null }, null)).toBe(
      'At once, when it was credited',
    )
    expect(availabilityText(t, 'en', credited, null)).toBe('2 days')
    expect(availabilityText(t, 'en', credited, '2026-12-03T15:00:00Z')).toMatch(
      /^From .+, 2 days after it was credited$/,
    )
    for (const releaseDelaySeconds of [0, 172_800]) {
      for (const availableAt of [null, '2026-12-03T15:00:00Z']) {
        expect(
          availabilityText(t, 'en', { releaseDelaySeconds, undoneAt: '2026-12-02T10:00:00Z' }, availableAt),
        ).toMatch(/^No longer: the return took it back on .+$/)
      }
    }
  })
})
