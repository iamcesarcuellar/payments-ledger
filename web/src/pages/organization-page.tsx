import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useActiveOrganization } from '@/app/active-organization'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { RoleBadge } from '@/components/role-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { formatDate } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { queryKeys, useMe, useMembers } from '@/lib/queries'
import { ROLES, type Member, type Organization, type Role } from '@/lib/types'

/** The active organization: its name and its members. What can be changed follows the caller's permissions. */
export function OrganizationPage() {
  const { t } = useTranslation()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return (
    <div>
      <PageHeader title={t('organization.title')} description={active.name} />
      <div className="mt-8 flex flex-col gap-8">
        <DetailsCard key={active.id} organization={active} />
        <MembersCard key={`members-${active.id}`} organization={active} />
      </div>
    </div>
  )
}

function DetailsCard({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const [name, setName] = useState(organization.name)
  const canRename = organization.permissions.includes('organization.rename')

  const rename = useMutation({
    mutationFn: (body: { name: string }) =>
      api<Organization>('/organization', { method: 'PATCH', body, organizationId: organization.id }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.me }),
  })

  return (
    <Card>
      <CardHeader
        title={t('organization.details')}
        description={t('organization.createdAt', { date: formatDate(organization.createdAt, i18n.language) })}
      />
      <CardBody>
        {canRename ? (
          <form
            className="flex max-w-lg flex-col gap-4"
            onSubmit={(event) => {
              event.preventDefault()
              rename.mutate({ name })
            }}
          >
            <Field label={t('organization.name')} htmlFor="organizationName">
              <div className="flex gap-3">
                <Input
                  id="organizationName"
                  required
                  maxLength={120}
                  value={name}
                  onChange={(event) => setName(event.target.value)}
                />
                <Button
                  type="submit"
                  variant="secondary"
                  disabled={rename.isPending || name.trim() === organization.name}
                >
                  {rename.isPending ? t('organization.saving') : t('organization.save')}
                </Button>
              </div>
            </Field>
            {rename.isError && <ErrorState of={rename} />}
            {rename.isSuccess && <Alert tone="success">{t('organization.saved')}</Alert>}
          </form>
        ) : (
          <dl className="text-sm">
            <dt className="text-neutral-500">{t('organization.name')}</dt>
            <dd className="mt-1 font-medium text-neutral-900">{organization.name}</dd>
          </dl>
        )}
      </CardBody>
    </Card>
  )
}

function MembersCard({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const me = useMe()
  const members = useMembers(organization.id)
  const canManage = organization.permissions.includes('members.manage')
  const canManageOwners = organization.permissions.includes('ownership.manage')
  const assignableRoles = ROLES.filter((role) => canManageOwners || role !== 'owner')

  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: queryKeys.members(organization.id) })
    await queryClient.invalidateQueries({ queryKey: queryKeys.me })
  }

  const changeRole = useMutation({
    mutationFn: ({ userId, role }: { userId: string; role: Role }) =>
      api<Member>(`/organization/members/${userId}`, {
        method: 'PATCH',
        body: { role },
        organizationId: organization.id,
      }),
    onSettled: refresh,
  })
  const remove = useMutation({
    mutationFn: (userId: string) =>
      api<void>(`/organization/members/${userId}`, { method: 'DELETE', organizationId: organization.id }),
    onSettled: refresh,
  })
  const error = changeRole.error ?? remove.error

  return (
    <Card>
      <CardHeader title={t('organization.members')} description={t('organization.membersHint')} />
      <CardBody className="flex flex-col gap-6">
        {error !== null && <ErrorState error={error} />}
        {members.isPending && <LoadingState />}
        {members.isError && <ErrorState of={members} />}
        {members.isSuccess && (
          <div className="overflow-x-auto">
            <DataTable label={t('organization.members')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('organization.columns.member')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('organization.columns.role')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('organization.columns.joinedAt')}
                  </th>
                  {canManage && (
                    <th scope="col" className="py-2 font-medium">
                      <span className="sr-only">{t('organization.columns.actions')}</span>
                    </th>
                  )}
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {members.data.items.map((member) => {
                  const editable = canManage && (canManageOwners || member.role !== 'owner')
                  const isMe = member.userId === me.data?.user.id
                  return (
                    <tr key={member.userId}>
                      <td className="py-3 pr-4">
                        <div className="font-medium text-neutral-900">
                          {member.displayName}
                          {isMe && (
                            <span className="ml-2 text-xs font-normal text-neutral-500">({t('organization.you')})</span>
                          )}
                        </div>
                        <div className="text-xs text-neutral-500">{member.email}</div>
                      </td>
                      <td className="py-3 pr-4">
                        {editable ? (
                          <Select
                            aria-label={t('organization.roleOf', { name: member.displayName })}
                            className="w-36"
                            value={member.role}
                            disabled={changeRole.isPending}
                            onChange={(event) =>
                              changeRole.mutate({ userId: member.userId, role: event.target.value as Role })
                            }
                          >
                            {assignableRoles.map((role) => (
                              <option key={role} value={role}>
                                {t(`roles.${role}`)}
                              </option>
                            ))}
                          </Select>
                        ) : (
                          <RoleBadge role={member.role} />
                        )}
                      </td>
                      <td className="py-3 pr-4 text-neutral-600">
                        <DateTime value={member.joinedAt} date />
                      </td>
                      {canManage && (
                        <td className="py-3 text-right">
                          {editable && (
                            <Button
                              variant="danger"
                              size="sm"
                              disabled={remove.isPending}
                              onClick={handler(async () => {
                                if (
                                  await confirm(
                                    t('organization.removeConfirm', {
                                      name: member.displayName,
                                      organization: organization.name,
                                    }),
                                  )
                                ) {
                                  remove.mutate(member.userId)
                                }
                              })}
                            >
                              {t('organization.remove')}
                            </Button>
                          )}
                        </td>
                      )}
                    </tr>
                  )
                })}
              </tbody>
            </DataTable>
          </div>
        )}
        {canManage && <AddMemberForm organization={organization} roles={assignableRoles} onAdded={refresh} />}
      </CardBody>
    </Card>
  )
}

function AddMemberForm({
  organization,
  roles,
  onAdded,
}: {
  organization: Organization
  roles: readonly Role[]
  onAdded: () => Promise<void>
}) {
  const { t } = useTranslation()
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('viewer')
  const idempotency = useIdempotencyKey()

  const add = useMutation({
    mutationFn: (body: { email: string; role: Role }) =>
      api<Member>('/organization/members', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor(body),
      }),
    onSuccess: async () => {
      idempotency.renew()
      setEmail('')
      await onAdded()
    },
  })

  return (
    <form
      className="flex flex-col gap-3 border-t border-neutral-200 pt-6"
      onSubmit={(event) => {
        event.preventDefault()
        add.mutate({ email, role })
      }}
    >
      <div>
        <h3 className="text-sm font-semibold text-neutral-900">{t('organization.addMember')}</h3>
        <p className="text-xs text-neutral-500">{t('organization.addMemberHint')}</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <div className="min-w-64 flex-1">
          <Field label={t('auth.fields.email')} htmlFor="memberEmail">
            <Input
              id="memberEmail"
              type="email"
              required
              maxLength={254}
              value={email}
              onChange={(event) => setEmail(event.target.value)}
            />
          </Field>
        </div>
        <div className="w-40">
          <Field label={t('organization.columns.role')} htmlFor="memberRole">
            <Select id="memberRole" value={role} onChange={(event) => setRole(event.target.value as Role)}>
              {roles.map((option) => (
                <option key={option} value={option}>
                  {t(`roles.${option}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        <Button type="submit" disabled={add.isPending}>
          {add.isPending ? t('organization.adding') : t('organization.add')}
        </Button>
      </div>
      {add.isError && <ErrorState of={add} />}
    </form>
  )
}
