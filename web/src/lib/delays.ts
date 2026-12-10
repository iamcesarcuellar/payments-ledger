import type { TFunction } from 'i18next'
import { formatDateTime } from './format'

/**
 * Release delays are whole seconds: zero means the money is available at once; otherwise a delay lasts from 1
 * minute to 30 days. A delay reads in the largest unit that divides it exactly, and is typed in minutes, hours
 * or days.
 */
export const MIN_DELAY = 60
export const MAX_DELAY = 2_592_000

export type DelayUnit = 'minutes' | 'hours' | 'days'

/** The units a delay is typed in, as the form lists them. */
export const DELAY_UNITS: readonly DelayUnit[] = ['minutes', 'hours', 'days']

const UNIT_SECONDS: Record<DelayUnit, number> = { minutes: 60, hours: 3_600, days: 86_400 }

/** Largest first: a delay reads in the first unit that divides it exactly. */
const READING_ORDER: readonly DelayUnit[] = ['days', 'hours', 'minutes']

function exactUnit(seconds: number): DelayUnit | undefined {
  return READING_ORDER.find((unit) => seconds % UNIT_SECONDS[unit] === 0)
}

/** A delay in the reader's language: "Available at once", "2 days", "90 minutes", or seconds when no unit divides it. */
export function formatDelay(t: TFunction, language: string, seconds: number): string {
  if (seconds === 0) {
    return t('delays.atOnce')
  }
  const unit = exactUnit(seconds)
  const count = unit === undefined ? seconds : seconds / UNIT_SECONDS[unit]
  return t(`delays.${unit ?? 'seconds'}`, { count, value: new Intl.NumberFormat(language).format(count) })
}

/**
 * When the net of a payment is or was available, in words: at once, from the instant its delay ended, or after its delay
 * while that instant is not known; and no longer, since the instant a completed return took it back.
 */
export function availabilityText(
  t: TFunction,
  language: string,
  charges: { releaseDelaySeconds: number; undoneAt: string | null },
  availableAt: string | null,
): string {
  if (charges.undoneAt !== null) {
    return t('charges.availableNoLonger', { date: formatDateTime(charges.undoneAt, language) })
  }
  if (charges.releaseDelaySeconds === 0) {
    return t('charges.availableAtOnce')
  }
  const delay = formatDelay(t, language, charges.releaseDelaySeconds)
  return availableAt === null
    ? delay
    : t('charges.availableFrom', { date: formatDateTime(availableAt, language), delay })
}

/** A delay as its form holds it: available at once, or a whole number of a unit. */
export interface DelayDraft {
  atOnce: boolean
  value: string
  unit: DelayUnit
}

/** The draft that shows a delay; one that no unit divides starts empty, in minutes. */
export function delayDraft(seconds: number): DelayDraft {
  if (seconds === 0) {
    return { atOnce: true, value: '', unit: 'days' }
  }
  const unit = exactUnit(seconds)
  return unit === undefined
    ? { atOnce: false, value: '', unit: 'minutes' }
    : { atOnce: false, value: String(seconds / UNIT_SECONDS[unit]), unit }
}

/** The seconds a draft stands for, or null when it is not a whole number or falls outside 1 minute to 30 days. */
export function draftSeconds(draft: DelayDraft): number | null {
  if (draft.atOnce) {
    return 0
  }
  const text = draft.value.trim()
  if (!/^\d{1,7}$/.test(text)) {
    return null
  }
  const seconds = Number.parseInt(text, 10) * UNIT_SECONDS[draft.unit]
  return seconds >= MIN_DELAY && seconds <= MAX_DELAY ? seconds : null
}
