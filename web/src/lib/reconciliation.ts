import type { TFunction } from 'i18next'
import type { DifferenceType, ReconciliationDifference, SettlementFileStatus } from './types'

/** The tone of a difference type's badge: what the rail lacks, what the ledger lacks, and the rest. */
export function differenceTone(type: DifferenceType): string {
  switch (type) {
    case 'missing_in_ledger':
      return 'border-sky-200 bg-sky-50 text-sky-800'
    case 'missing_in_rail':
      return 'border-amber-200 bg-amber-50 text-amber-800'
    case 'amount_mismatch':
      return 'border-violet-200 bg-violet-50 text-violet-800'
    case 'duplicate':
      return 'border-rose-200 bg-rose-50 text-rose-800'
    case 'late':
      return 'border-neutral-300 bg-neutral-100 text-neutral-800'
  }
}

/** The tone of the badge that says where a difference stands: its type's while it is open, and that of what is settled after. */
export function differenceStateTone(difference: Pick<ReconciliationDifference, 'type' | 'status'>): string {
  return difference.status === 'open'
    ? differenceTone(difference.type)
    : 'border-emerald-200 bg-emerald-50 text-emerald-800'
}

/** The tone of a file status's badge. */
export function fileTone(status: SettlementFileStatus): string {
  switch (status) {
    case 'reconciled':
      return 'border-emerald-200 bg-emerald-50 text-emerald-800'
    case 'rejected':
      return 'border-red-200 bg-red-50 text-red-800'
    case 'validated':
      return 'border-accent-600/30 bg-accent-50 text-accent-700'
    case 'waiting_previous':
      return 'border-amber-200 bg-amber-50 text-amber-800'
  }
}

/**
 * Where a difference stands, in words: open (and, where the reader knows it, waiting for the approval of its adjustment),
 * or how it closed (with how long the missing part took, when it did).
 */
export function differenceState(t: TFunction, difference: ReconciliationDifference, adjustmentWaits = false): string {
  if (difference.status === 'open') {
    return t(
      adjustmentWaits ? 'reconciliation.differenceStates.awaitingApproval' : 'reconciliation.differenceStates.open',
    )
  }
  const how = difference.closedHow ?? 'adjusted'
  if (difference.lateByMs === null) {
    return t(`reconciliation.differenceStates.${how}`)
  }
  return t(`reconciliation.differenceStates.${how}After`, { duration: durationText(t, difference.lateByMs) })
}

/** A duration in milliseconds as the panel says it: seconds, minutes, hours or days, rounded down. */
export function durationText(t: TFunction, millis: number): string {
  const seconds = Math.floor(millis / 1000)
  if (seconds < 60) return t('reconciliation.durations.seconds', { count: seconds })
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return t('reconciliation.durations.minutes', { count: minutes })
  const hours = Math.floor(minutes / 60)
  if (hours < 48) return t('reconciliation.durations.hours', { count: hours })
  return t('reconciliation.durations.days', { count: Math.floor(hours / 24) })
}

/** A file's name as the panel lists it: its number and its settlement date. */
export function fileName(t: TFunction, sequence: number | null): string {
  return sequence === null
    ? t('reconciliation.files.unnumbered')
    : t('reconciliation.files.number', { number: sequence })
}

/** A day of the rail (YYYY-MM-DD) as a date the formatter reads in any time zone: noon of that day in UTC. */
export function railDay(date: string): string {
  return `${date}T12:00:00Z`
}
