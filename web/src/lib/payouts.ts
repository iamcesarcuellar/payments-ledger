import type { TFunction } from 'i18next'
import type { PayoutDestination } from './types'

/** A destination's bank as the panel names it: the directory's name, or its code when the directory did not list it. */
export function bankName(t: TFunction, destination: Pick<PayoutDestination, 'bankCode' | 'bankName'>): string {
  return destination.bankName ?? t('destinations.unlistedBank', { code: destination.bankCode })
}

/** A destination in one line: its bank, the kind of account and its number. */
export function destinationText(t: TFunction, destination: PayoutDestination): string {
  return t('destinations.line', {
    bank: bankName(t, destination),
    type: t(`bankAccountTypes.${destination.accountType}`),
    number: destination.accountNumber,
  })
}

/** The translation key of a bank file's type: a batch (pain.001), a status report (pain.002) or a return notice (camt.054). */
export function bankFileKind(type: string): 'batch' | 'status_report' | 'return_notice' | 'other' {
  if (type.startsWith('pain.001')) return 'batch'
  if (type.startsWith('pain.002')) return 'status_report'
  if (type.startsWith('camt.054')) return 'return_notice'
  return 'other'
}
