import type { Origin } from './types'

/** Where the operation an entry comes from is shown in the panel, if anywhere. */
export function originLink(origin: Origin): string | null {
  switch (origin.type) {
    case 'hold':
      return `/holds/${origin.id}`
    case 'incoming_payment':
      return `/payments/${origin.id}`
    case 'payout':
      return `/payouts/${origin.id}`
    case 'reconciliation_resolution':
      return `/reconciliation/adjustments/${origin.id}`
    default:
      return null
  }
}

/** The origin types an entry may come from, for the explorer's filter. */
export const ORIGIN_TYPES = [
  'incoming_payment',
  'payment_return',
  'hold',
  'payout',
  'reconciliation_resolution',
] as const
