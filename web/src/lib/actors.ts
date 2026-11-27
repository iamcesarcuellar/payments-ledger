import type { TFunction } from 'i18next'
import { SYSTEM_ACTOR, type Member } from './types'

/** Who did something: a member by name, the system (the rail's answers, the worker's jobs), or a former member. */
export function actorName(t: TFunction, members: readonly Member[] | undefined, userId: string): string {
  if (userId === SYSTEM_ACTOR) {
    return t('common.systemActor')
  }
  return members?.find((member) => member.userId === userId)?.displayName ?? t('common.formerMember')
}
