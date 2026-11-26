import type { TFunction } from 'i18next'
import { ApiError } from './api'

/**
 * A translated sentence for any failure: API problems by their type, everything else as a network
 * error. A problem's currency, when it names one, can appear in the sentence.
 */
export function problemMessage(t: TFunction, error: unknown): string {
  if (error instanceof ApiError) {
    const currency = typeof error.problem.currency === 'string' ? error.problem.currency : ''
    return t(`problems.${error.code}`, { currency, defaultValue: t('problems.unknown') })
  }
  return t('problems.network')
}
