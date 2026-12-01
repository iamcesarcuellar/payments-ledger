import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { Plus } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useActiveOrganization } from '@/app/active-organization'
import { CopyButton } from '@/components/copy-button'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { formatDateTime } from '@/lib/format'
import { useIdempotencyKey } from '@/lib/idempotency'
import { queryKeys, useMembers, useTokenScopes, useTokens } from '@/lib/queries'
import type { ApiToken, ApiTokenStatus, Organization, Permission } from '@/lib/types'

/**
 * The organization's API tokens: bearer credentials with scopes, of this product's own, for a system that uses the API
 * without a person's session. Owners and admins see them and, in person, create and revoke them. A new token's secret is
 * shown once, right after it is created; the server keeps only its fingerprint.
 */
export function TokensPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Tokens key={active.id} organization={active} />
}

function Tokens({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const canView = organization.permissions.includes('tokens.view')
  const canManage = organization.permissions.includes('tokens.manage')
  const tokens = useTokens(organization.id, canView)
  const members = useMembers(organization.id)
  const [creating, setCreating] = useState(false)
  const [created, setCreated] = useState<ApiToken | null>(null)

  if (!canView) {
    return (
      <div>
        <PageHeader title={t('tokens.title')} description={t('tokens.description')} />
        <div className="mt-6">
          <Alert>{t('tokens.notAllowed')}</Alert>
        </div>
      </div>
    )
  }
  const items = tokens.data?.items ?? []
  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('tokens.title')} description={t('tokens.description')} />
        {canManage && !creating && (
          <Button
            onClick={() => {
              setCreating(true)
              setCreated(null)
            }}
          >
            <Plus className="size-4" aria-hidden />
            {t('tokens.new')}
          </Button>
        )}
      </div>
      <div className="mt-4">
        <Alert>{t('tokens.note')}</Alert>
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {created?.secret !== undefined && <SecretAlert token={created} secret={created.secret} />}
        {created !== null && created.secret === undefined && (
          // A creation asked for again after its answer was lost: the API answers the same token without its secret,
          // which it never keeps (ADR 86), so the screen says what happened and what to do.
          <Alert tone="warning">{t('tokens.secret.lost', { name: created.name })}</Alert>
        )}
        {creating && (
          <NewTokenForm
            organization={organization}
            onCancel={() => setCreating(false)}
            onCreated={(token) => {
              setCreating(false)
              setCreated(token)
            }}
          />
        )}
        {tokens.isPending && <LoadingState />}
        {tokens.isError && <ErrorState of={tokens} />}
        {tokens.isSuccess && items.length === 0 && (
          <EmptyState>{canManage ? t('tokens.emptyManage') : t('tokens.empty')}</EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('tokens.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('tokens.columns.name')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('tokens.columns.scopes')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('tokens.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('tokens.columns.lastUsed')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('tokens.columns.created')}
                  </th>
                  <th scope="col" className="py-2 pr-6 font-medium">
                    <span className="sr-only">{t('tokens.columns.actions')}</span>
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((token) => (
                  <TokenRow
                    key={token.id}
                    organization={organization}
                    token={token}
                    members={members.data?.items}
                    canManage={canManage}
                  />
                ))}
              </tbody>
            </DataTable>
          </Card>
        )}
      </div>
    </div>
  )
}

function TokenRow({
  organization,
  token,
  members,
  canManage,
}: {
  organization: Organization
  token: ApiToken
  members: Parameters<typeof actorName>[1]
  canManage: boolean
}) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const [confirming, setConfirming] = useState(false)
  const revoke = useMutation({
    mutationFn: () =>
      api<ApiToken>(`/organization/tokens/${encodeURIComponent(token.id)}/revoke`, {
        method: 'POST',
        organizationId: organization.id,
      }),
    onSuccess: async () => {
      setConfirming(false)
      await queryClient.invalidateQueries({ queryKey: queryKeys.tokens(organization.id) })
    },
  })
  return (
    <tr className="align-top">
      <td className="py-2.5 pr-4 pl-6">
        <div className="font-medium text-neutral-900">{token.name}</div>
        <div className="font-mono text-xs text-neutral-500">{t('tokens.prefix', { prefix: token.prefix })}</div>
      </td>
      <td className="py-2.5 pr-4">
        <div className="flex max-w-md flex-wrap gap-1">
          {token.scopes.map((scope) => (
            <Badge key={scope} title={scope}>
              {t(`permissionNames.${scope}`)}
            </Badge>
          ))}
        </div>
      </td>
      <td className="py-2.5 pr-4">
        <TokenStatusBadge status={token.status} />
        {token.expiresAt !== null && token.status !== 'revoked' && (
          <div className="mt-1 text-xs text-neutral-500">
            {t('tokens.expires', { date: formatDateTime(token.expiresAt, i18n.language) })}
          </div>
        )}
        {token.revokedAt !== null && (
          <div className="mt-1 text-xs text-neutral-500">
            {t('tokens.revokedOn', { date: formatDateTime(token.revokedAt, i18n.language) })}
          </div>
        )}
      </td>
      <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">
        {token.lastUsedAt === null ? t('tokens.neverUsed') : formatDateTime(token.lastUsedAt, i18n.language)}
      </td>
      <td className="py-2.5 pr-4 text-neutral-600">
        <div className="whitespace-nowrap">
          <DateTime value={token.createdAt} date />
        </div>
        <div className="text-xs text-neutral-500">{actorName(t, members, token.createdBy)}</div>
      </td>
      <td className="py-2.5 pr-6 text-right">
        {canManage && token.status !== 'revoked' && !confirming && (
          <Button size="sm" variant="danger" onClick={() => setConfirming(true)}>
            {t('tokens.revoke')}
          </Button>
        )}
        {confirming && (
          <div className="flex flex-col items-end gap-2">
            <p className="max-w-56 text-xs text-neutral-600">{t('tokens.revokeConfirm')}</p>
            <div className="flex gap-2">
              <Button size="sm" variant="danger" disabled={revoke.isPending} onClick={() => revoke.mutate()}>
                {t('tokens.revokeNow')}
              </Button>
              <Button size="sm" variant="ghost" disabled={revoke.isPending} onClick={() => setConfirming(false)}>
                {t('common.cancel')}
              </Button>
            </div>
            {revoke.isError && <ErrorState of={revoke} />}
          </div>
        )}
      </td>
    </tr>
  )
}

function TokenStatusBadge({ status }: { status: ApiTokenStatus }) {
  const { t } = useTranslation()
  return (
    <Badge
      className={cn(
        status === 'active' && 'border-emerald-200 bg-emerald-50 text-emerald-800',
        status === 'expired' && 'border-amber-200 bg-amber-50 text-amber-800',
        status === 'revoked' && 'text-neutral-500',
      )}
    >
      {t(`tokenStatuses.${status}`)}
    </Badge>
  )
}

/** The secret of a token just created: shown this once, with a button to copy it. */
function SecretAlert({ token, secret }: { token: ApiToken; secret: string }) {
  const { t } = useTranslation()
  return (
    <Alert tone="success">
      <p className="font-medium">{t('tokens.secret.created', { name: token.name })}</p>
      <div className="mt-2 flex flex-wrap items-center gap-3">
        <code className="rounded border border-emerald-200 bg-white px-2 py-1 font-mono text-xs break-all text-neutral-900">
          {secret}
        </code>
        <CopyButton text={secret} label={t('tokens.secret.copy')} />
      </div>
      <p className="mt-2">{t('tokens.secret.once')}</p>
    </Alert>
  )
}

interface CreateTokenBody {
  name: string
  scopes: Permission[]
  expiresAt?: string
}

const LIFETIMES = ['never', '1', '30', '90', '365'] as const
type Lifetime = (typeof LIFETIMES)[number]

/**
 * A new token: a name, the scopes it may use (among those the creator holds; what only a person does is never offered)
 * and when it expires. The idempotency key covers every retry of the same submission.
 */
function NewTokenForm({
  organization,
  onCancel,
  onCreated,
}: {
  organization: Organization
  onCancel: () => void
  onCreated: (token: ApiToken) => void
}) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const scopes = useTokenScopes(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [name, setName] = useState('')
  const [lifetime, setLifetime] = useState<Lifetime>('90')
  const [selected, setSelected] = useState<ReadonlySet<Permission>>(new Set())
  const offered = (scopes.data?.grantable ?? []).filter((scope) => organization.permissions.includes(scope))
  const chosen = offered.filter((scope) => selected.has(scope))
  const ready = name.trim() !== '' && chosen.length > 0

  const expiry = useRef<{ lifetime: Lifetime; at: string } | null>(null)
  const create = useMutation({
    mutationFn: (body: CreateTokenBody) =>
      api<ApiToken>('/organization/tokens', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
      }),
    onSuccess: async (token) => {
      renew()
      expiry.current = null
      await queryClient.invalidateQueries({ queryKey: queryKeys.tokens(organization.id) })
      onCreated(token)
    },
  })

  const toggle = (scope: Permission) =>
    setSelected((current) => {
      const next = new Set(current)
      if (next.has(scope)) {
        next.delete(scope)
      } else {
        next.add(scope)
      }
      return next
    })

  const submit = () => {
    const body: CreateTokenBody = { name: name.trim(), scopes: chosen }
    if (lifetime !== 'never') {
      // A retry of the same token (its answer lost) sends the expiry of the first attempt, so the body and its key are
      // the same and the API makes one token; a new token or another lifetime counts from now.
      if (expiry.current?.lifetime !== lifetime) {
        const at = new Date()
        at.setDate(at.getDate() + Number(lifetime))
        expiry.current = { lifetime, at: at.toISOString() }
      }
      body.expiresAt = expiry.current.at
    }
    create.mutate(body)
  }

  return (
    <Card>
      <CardHeader title={t('tokens.form.title')} description={t('tokens.form.hint')} />
      <CardBody>
        <form
          className="flex flex-col gap-5"
          onSubmit={(event) => {
            event.preventDefault()
            if (ready) {
              submit()
            }
          }}
        >
          <div className="grid gap-4 md:grid-cols-2">
            <Field label={t('tokens.form.name')} htmlFor="tokenName" hint={t('tokens.form.nameHint')}>
              <Input
                id="tokenName"
                maxLength={80}
                autoComplete="off"
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            <Field label={t('tokens.form.expiry')} htmlFor="tokenExpiry">
              <Select
                id="tokenExpiry"
                value={lifetime}
                onChange={(event) => setLifetime(event.target.value as Lifetime)}
              >
                {LIFETIMES.map((option) => (
                  <option key={option} value={option}>
                    {t(`tokens.form.lifetimes.${option}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <fieldset className="rounded-md border border-neutral-200 px-4 pt-2 pb-4">
            <legend className="px-1 text-sm font-medium text-neutral-900">{t('tokens.form.scopes')}</legend>
            <p className="text-xs text-neutral-500">{t('tokens.form.scopesHint')}</p>
            {scopes.isPending && <LoadingState className="mt-2" />}
            {scopes.isError && <ErrorState of={scopes} />}
            <div className="mt-3 grid gap-x-6 gap-y-2 sm:grid-cols-2">
              {offered.map((scope) => (
                <label
                  key={scope}
                  htmlFor={`scope-${scope}`}
                  className="flex items-start gap-2 text-sm text-neutral-800"
                >
                  <input
                    id={`scope-${scope}`}
                    type="checkbox"
                    className="mt-0.5 size-4 shrink-0 accent-accent-600"
                    checked={selected.has(scope)}
                    onChange={() => toggle(scope)}
                  />
                  <span className="min-w-0">
                    <span className="block">{t(`permissionNames.${scope}`)}</span>
                    <span className="block font-mono text-xs text-neutral-500">{scope}</span>
                  </span>
                </label>
              ))}
            </div>
            {scopes.data !== undefined && (
              <p className="mt-3 text-xs text-neutral-500">
                {t('tokens.form.peopleOnly', {
                  scopes: scopes.data.peopleOnly.map((scope) => t(`permissionNames.${scope}`)).join(', '),
                })}
              </p>
            )}
          </fieldset>
          {create.isError && <ErrorState of={create} />}
          <div className="flex items-center gap-3">
            <Button type="submit" disabled={create.isPending || !ready}>
              {create.isPending ? t('tokens.form.submitting') : t('tokens.form.submit')}
            </Button>
            <Button variant="ghost" disabled={create.isPending} onClick={onCancel}>
              {t('common.cancel')}
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}
