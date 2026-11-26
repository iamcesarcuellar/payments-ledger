import type { TFunction } from 'i18next'
import { ApiError } from './api'

/** A translated sentence for any failure: API problems by their type, everything else as a network error. */
export function problemMessage(t: TFunction, error: unknown): string {
  if (error instanceof ApiError) {
    return t(`problems.${error.code}`, { defaultValue: t('problems.unknown') })
  }
  return t('problems.network')
}
