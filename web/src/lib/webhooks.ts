import type { TFunction } from 'i18next'

/**
 * An event type through its translation, or as it came when the panel does not know it. Types such as payment.accepted
 * are nested keys of webhookEventTypes: the dot of the type is the key separator.
 */
export function eventTypeName(t: TFunction, type: string): string {
  return t(`webhookEventTypes.${type}`, { defaultValue: type })
}

/**
 * The group a topic's events belong to, for the translation key of its name: payments (with returns and refunds),
 * payouts, reconciliation, or another.
 */
export function topicGroup(topic: string): 'payments' | 'payouts' | 'reconciliation' | 'other' {
  if (topic.startsWith('ledger.payments.')) return 'payments'
  if (topic.startsWith('ledger.payouts.')) return 'payouts'
  if (topic.startsWith('ledger.reconciliation.')) return 'reconciliation'
  return 'other'
}

/** A JSON value, or a text that holds one, indented for reading; any other text as it came. */
export function prettyJson(value: unknown): string {
  if (typeof value === 'string') {
    try {
      return JSON.stringify(JSON.parse(value) as unknown, null, 2)
    } catch {
      return value
    }
  }
  return JSON.stringify(value, null, 2)
}
