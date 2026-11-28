import { Bot, KeyRound, User } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { actorKind, actorName } from '@/lib/actors'
import { useMembers, useTokens } from '@/lib/queries'
import type { Organization } from '@/lib/types'

/**
 * The one way the panel says who did something: a member by name, an API token (by its name to whoever may see the
 * organization's tokens), or the system, each with its own icon besides its words.
 */
export function Actor({ organization, id }: { organization: Organization; id: string }) {
  const { t } = useTranslation()
  const members = useMembers(organization.id)
  const tokens = useTokens(organization.id, organization.permissions.includes('tokens.view'))
  const kind = actorKind(id)
  const Icon = kind === 'system' ? Bot : kind === 'token' ? KeyRound : User
  return (
    <span className="inline-flex max-w-full min-w-0 items-center gap-1.5">
      <Icon className="size-3.5 shrink-0 text-neutral-500" aria-hidden />
      <span className="min-w-0 break-words">{actorName(t, members.data?.items, id, tokens.data?.items)}</span>
    </span>
  )
}
