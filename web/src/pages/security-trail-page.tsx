import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Actor } from '@/components/actor'
import { DateTime } from '@/components/date-time'
import { Identifier } from '@/components/identifier'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Card } from '@/components/ui/card'
import { DataTable } from '@/components/ui/data-table'
import { LoadMore } from '@/components/ui/load-more'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { useMembers, useSecurityEvents, useTokens } from '@/lib/queries'
import type { Organization, SecurityEvent } from '@/lib/types'

/**
 * The organization's security trail: sign-ins and their failures, the waits they imposed, sign-outs, API tokens,
 * invitations, roles, removals and decisions on adjustments, each with who, when and from which address. Owners and
 * admins read it in person; no row of it ever changes.
 */
export function SecurityTrailPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <SecurityTrail key={active.id} organization={active} />
}

function SecurityTrail({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const canView = organization.permissions.includes('security.view')
  const events = useSecurityEvents(organization.id, canView)
  const items = events.data?.pages.flatMap((page) => page.items) ?? []
  if (!canView) {
    return (
      <div>
        <PageHeader title={t('securityTrail.title')} description={t('securityTrail.description')} />
        <div className="mt-6">
          <Alert>{t('securityTrail.notAllowed')}</Alert>
        </div>
      </div>
    )
  }
  return (
    <div>
      <PageHeader title={t('securityTrail.title')} description={t('securityTrail.description')} />
      <div className="mt-4">
        <Alert>{t('securityTrail.note')}</Alert>
      </div>
      <div className="mt-6 flex flex-col gap-6">
        {events.isPending && <LoadingState />}
        {events.isError && <ErrorState of={events} />}
        {events.isSuccess && items.length === 0 && <EmptyState>{t('securityTrail.empty')}</EmptyState>}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('securityTrail.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('securityTrail.columns.occurredAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('securityTrail.columns.event')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('securityTrail.columns.actor')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('securityTrail.columns.concerns')}
                  </th>
                  <th scope="col" className="py-2 pr-6 font-medium">
                    {t('securityTrail.columns.address')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((event) => (
                  <tr key={event.id} className="align-top">
                    <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                      <DateTime value={event.occurredAt} />
                    </td>
                    <td className="py-2.5 pr-4">
                      <div>{t(`securityTrail.kinds.${event.kind}`)}</div>
                      <EventDetail event={event} />
                    </td>
                    <td className="py-2.5 pr-4">
                      {event.actorId === null ? (
                        <span className="text-neutral-500">{t('securityTrail.nobody')}</span>
                      ) : (
                        <Actor organization={organization} id={event.actorId} />
                      )}
                    </td>
                    <td className="py-2.5 pr-4">
                      <Concerns organization={organization} event={event} />
                    </td>
                    <td className="py-2.5 pr-6">
                      {event.address === null ? (
                        <span className="text-neutral-500">{t('securityTrail.noAddress')}</span>
                      ) : (
                        <span className="font-mono text-xs break-all">{event.address}</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </DataTable>
            <div className="border-t border-neutral-200 px-6 py-3">
              <LoadMore
                hasNextPage={events.hasNextPage}
                isFetchingNextPage={events.isFetchingNextPage}
                fetchNextPage={events.fetchNextPage}
                shown={items.length}
              />
            </div>
          </Card>
        )}
      </div>
    </div>
  )
}

/** What the row adds to its kind: the wait imposed, the role given, or the role before. */
function EventDetail({ event }: { event: SecurityEvent }) {
  const { t } = useTranslation()
  let detail: string | null = null
  if (event.waitSeconds !== null) {
    detail = t('securityTrail.wait', { count: event.waitSeconds })
  } else if (event.role !== null && event.previousRole !== null) {
    detail = t('securityTrail.roleChange', {
      previous: t(`roles.${event.previousRole}`),
      role: t(`roles.${event.role}`),
    })
  } else if (event.role !== null) {
    detail = t('securityTrail.role', { role: t(`roles.${event.role}`) })
  } else if (event.previousRole !== null) {
    detail = t('securityTrail.previousRole', { role: t(`roles.${event.previousRole}`) })
  }
  return detail === null ? null : <div className="text-xs text-neutral-500">{detail}</div>
}

/** Whom or what the row is about: a person by name, a token by its name, an invitation, or an adjustment to open. */
function Concerns({ organization, event }: { organization: Organization; event: SecurityEvent }) {
  const { t } = useTranslation()
  const members = useMembers(organization.id)
  const tokens = useTokens(organization.id, organization.permissions.includes('tokens.view'))
  const member =
    event.userId === null ? undefined : members.data?.items.find((candidate) => candidate.userId === event.userId)
  let person: ReactNode = null
  if (member !== undefined) {
    person = member.displayName
  } else if (event.userId !== null) {
    person = (
      <span className="inline-flex max-w-full min-w-0 items-center gap-1.5">
        <span className="text-neutral-600">{t('common.formerMember')}</span>
        <Identifier value={event.userId} />
      </span>
    )
  }
  let subject: ReactNode = null
  if (event.subjectId !== null) {
    if (event.kind === 'token_created' || event.kind === 'token_revoked') {
      const token = tokens.data?.items.find((candidate) => candidate.id === event.subjectId)
      subject = token === undefined ? t('common.tokenActor') : t('common.namedTokenActor', { name: token.name })
    } else if (event.kind === 'adjustment_approved' || event.kind === 'adjustment_rejected') {
      subject = (
        <Link to={`/reconciliation/adjustments/${event.subjectId}`} className="text-accent-700 hover:underline">
          {t('securityTrail.adjustment')}
        </Link>
      )
    } else {
      subject = (
        <span className="inline-flex max-w-full min-w-0 items-center gap-1.5">
          <span className="text-neutral-600">{t('securityTrail.invitation')}</span>
          <Identifier value={event.subjectId} />
        </span>
      )
    }
  }
  if (person === null && subject === null) {
    return null
  }
  return (
    <div className="flex min-w-0 flex-col gap-0.5">
      {person !== null && <span className="break-words">{person}</span>}
      {subject !== null && <span className="text-xs">{subject}</span>}
    </div>
  )
}
