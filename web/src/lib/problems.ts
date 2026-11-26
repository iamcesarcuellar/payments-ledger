import type { TFunction } from 'i18next'
import { ApiError } from './api'

/**
 * A translated sentence for any failure: API problems by their type, everything else as a network
 * error. A problem's currency, when it names one, can appear in the sentence, and a hold's status picks
 * the sentence's variant (problems.hold-not-active_captured, for instance).
 */
export function problemMessage(t: TFunction, error: unknown): string {
  if (error instanceof ApiError) {
    const currency = typeof error.problem.currency === 'string' ? error.problem.currency : ''
    const context = typeof error.problem.holdStatus === 'string' ? error.problem.holdStatus : undefined
    return t(`problems.${error.code}`, { currency, context, defaultValue: t('problems.unknown') })
  }
  return t('problems.network')
}
