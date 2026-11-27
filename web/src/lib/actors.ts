import type { TFunction } from 'i18next'
import { SYSTEM_ACTOR, type ActorKind, type ApiToken, type Member } from './types'

/**
 * The kind of actor an identifier names, as the API tells it: the system for the nil UUID, an API token for a UUID
 * version 8, a person otherwise.
 */
export function actorKind(id: string): ActorKind {
  if (id === SYSTEM_ACTOR) {
    return 'system'
  }
  return id.charAt(14) === '8' ? 'token' : 'person'
}

/**
 * Who did something: a member by name, the system (the rail's answers, the worker's jobs), an API token (by its name when
 * the reader may see the organization's tokens), or a former member.
 */
export function actorName(
  t: TFunction,
  members: readonly Member[] | undefined,
  id: string,
  tokens?: readonly ApiToken[] | undefined,
): string {
  const kind = actorKind(id)
  if (kind === 'system') {
    return t('common.systemActor')
  }
  if (kind === 'token') {
    const token = tokens?.find((candidate) => candidate.id === id)
    return token === undefined ? t('common.tokenActor') : t('common.namedTokenActor', { name: token.name })
  }
  return members?.find((member) => member.userId === id)?.displayName ?? t('common.formerMember')
}
