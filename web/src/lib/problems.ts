import type { TFunction } from 'i18next'
import { ApiError } from './api'

/**
 * A translated sentence for any failure: API problems by their type, everything else as a network
 * error. A problem's currency, when it names one, can appear in the sentence, and a hold's status picks
 * the sentence's variant (problems.hold-not-active_captured, for instance). A password's limits appear in the
 * sentences of a password refused, and a wait in minutes in that of too many requests.
 */
export function problemMessage(t: TFunction, error: unknown): string {
  if (error instanceof ApiError) {
    const currency = typeof error.problem.currency === 'string' ? error.problem.currency : ''
    const context = typeof error.problem.holdStatus === 'string' ? error.problem.holdStatus : undefined
    const limits = {
      minLength: typeof error.problem.minLength === 'number' ? error.problem.minLength : '',
      maxLength: typeof error.problem.maxLength === 'number' ? error.problem.maxLength : '',
    }
    const retryAfter = typeof error.problem.retryAfter === 'number' ? error.problem.retryAfter : undefined
    const wait = retryAfter === undefined ? {} : { count: Math.max(1, Math.ceil(retryAfter / 60)) }
    return t(`problems.${error.code}`, { currency, context, ...limits, ...wait, defaultValue: t('problems.unknown') })
  }
  return t('problems.network')
}
