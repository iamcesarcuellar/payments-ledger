import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { WebhookSecretAlert } from '@/components/webhook-secret'
import { WebhookStatusBadge } from '@/components/webhook-status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { api } from '@/lib/api'
import { useIdempotencyKey } from '@/lib/idempotency'
import { queryKeys, useWebhookEventTypes, useWebhooks } from '@/lib/queries'
import type { Organization, Webhook, WebhookEventType } from '@/lib/types'
import { eventTypeName, topicGroup } from '@/lib/webhooks'

/**
 * The organization's webhooks: the addresses its events are delivered to, each with its status and its failures in a row,
 * and, for those who manage webhooks, a new one. A new webhook's secret is shown once, right after it is created.
 */
export function WebhooksPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Webhooks key={active.id} organization={active} />
}

function Webhooks({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const webhooks = useWebhooks(organization.id)
  const canManage = organization.permissions.includes('webhooks.manage')
  const [creating, setCreating] = useState(false)
  const [created, setCreated] = useState<Webhook | null>(null)
  const items = webhooks.data?.items ?? []

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('webhooks.title')} description={t('webhooks.description')} />
        {canManage && !creating && (
          <Button
            onClick={() => {
              setCreating(true)
              setCreated(null)
            }}
          >
            <Plus className="size-4" aria-hidden />
            {t('webhooks.new')}
          </Button>
        )}
      </div>
      <div className="mt-4">
        <Alert>{t('webhooks.deliveryNote')}</Alert>
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {created !== null && (
          <div className="flex flex-col gap-2">
            {created.secret !== undefined && <WebhookSecretAlert secret={created.secret} rotated={false} />}
            <Link to={`/webhooks/${created.id}`} className="text-sm font-medium text-accent-700 hover:underline">
              {t('webhooks.openCreated')}
            </Link>
          </div>
        )}
        {creating && (
          <NewWebhookForm
            organization={organization}
            onCancel={() => setCreating(false)}
            onCreated={(webhook) => {
              setCreating(false)
              setCreated(webhook)
            }}
          />
        )}
        {webhooks.isPending && <LoadingState />}
        {webhooks.isError && <ErrorState of={webhooks} />}
        {webhooks.isSuccess && items.length === 0 && (
          <EmptyState>{canManage ? t('webhooks.emptyManage') : t('webhooks.empty')}</EmptyState>
        )}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('webhooks.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('webhooks.columns.description')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhooks.columns.url')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhooks.columns.types')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhooks.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('webhooks.columns.failures')}
                  </th>
                  <th scope="col" className="py-2 pr-6 font-medium">
                    {t('webhooks.columns.createdAt')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((webhook) => (
                  <tr key={webhook.id}>
                    <td className="py-2.5 pr-4 pl-6">
                      <Link to={`/webhooks/${webhook.id}`} className="font-medium text-accent-700 hover:underline">
                        {webhook.description.trim() === '' ? t('webhooks.untitled') : webhook.description}
                      </Link>
                    </td>
                    <td className="py-2.5 pr-4">
                      <span className="font-mono text-xs break-all text-neutral-700">{webhook.url}</span>
                    </td>
                    <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">
                      {t('webhooks.typeCount', { count: webhook.eventTypes.length })}
                    </td>
                    <td className="py-2.5 pr-4">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <WebhookStatusBadge status={webhook.status} />
                        {webhook.status === 'disabled' && webhook.disabledReason !== null && (
                          <span className="text-xs text-neutral-500">
                            {t(`webhookDisabledReasons.${webhook.disabledReason}`)}
                          </span>
                        )}
                      </div>
                    </td>
                    <td className="py-2.5 pr-4 text-right tabular-nums">{webhook.consecutiveFailures}</td>
                    <td className="py-2.5 pr-6 whitespace-nowrap text-neutral-600">
                      <DateTime value={webhook.createdAt} date />
                    </td>
                  </tr>
                ))}
              </tbody>
            </DataTable>
          </Card>
        )}
      </div>
    </div>
  )
}

interface CreateWebhookBody {
  url: string
  description: string
  eventTypes: string[]
}

interface TopicGroup {
  topic: string
  types: WebhookEventType[]
}

/** The offered event types by topic, in the order the API lists them, each type once. */
function byTopic(offered: readonly WebhookEventType[]): TopicGroup[] {
  const groups = new Map<string, WebhookEventType[]>()
  const seen = new Set<string>()
  for (const item of offered) {
    if (seen.has(item.type)) continue
    seen.add(item.type)
    const types = groups.get(item.topic) ?? []
    types.push(item)
    groups.set(item.topic, types)
  }
  return [...groups.entries()].map(([topic, types]) => ({ topic, types }))
}

/**
 * A new webhook: its address, a description and the event types it takes, by topic. The idempotency key covers every retry
 * of the same submission, so a double click or a lost answer creates one webhook.
 */
function NewWebhookForm({
  organization,
  onCancel,
  onCreated,
}: {
  organization: Organization
  onCancel: () => void
  onCreated: (webhook: Webhook) => void
}) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const eventTypes = useWebhookEventTypes(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [url, setUrl] = useState('')
  const [description, setDescription] = useState('')
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set())
  const groups = byTopic(eventTypes.data?.items ?? [])
  const chosen = groups.flatMap((group) => group.types.map((item) => item.type)).filter((type) => selected.has(type))
  const ready = url.trim() !== '' && description.trim() !== '' && chosen.length > 0

  const create = useMutation({
    mutationFn: (body: CreateWebhookBody) =>
      api<Webhook>('/webhooks', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
      }),
    onSuccess: async (webhook) => {
      renew()
      await queryClient.invalidateQueries({ queryKey: queryKeys.webhookList(organization.id) })
      onCreated(webhook)
    },
  })

  const toggle = (type: string) =>
    setSelected((current) => {
      const next = new Set(current)
      if (next.has(type)) {
        next.delete(type)
      } else {
        next.add(type)
      }
      return next
    })

  const setAll = (types: readonly WebhookEventType[], on: boolean) =>
    setSelected((current) => {
      const next = new Set(current)
      for (const item of types) {
        if (on) {
          next.add(item.type)
        } else {
          next.delete(item.type)
        }
      }
      return next
    })

  return (
    <Card>
      <CardHeader title={t('webhooks.form.title')} description={t('webhooks.form.hint')} />
      <CardBody>
        <form
          className="flex flex-col gap-5"
          onSubmit={(event) => {
            event.preventDefault()
            if (ready) {
              create.mutate({ url: url.trim(), description: description.trim(), eventTypes: chosen })
            }
          }}
        >
          <div className="grid gap-4 md:grid-cols-2">
            <Field label={t('webhooks.form.url')} htmlFor="webhookUrl" hint={t('webhooks.form.urlHint')}>
              <Input
                id="webhookUrl"
                inputMode="url"
                autoComplete="off"
                spellCheck={false}
                className="font-mono"
                value={url}
                onChange={(event) => setUrl(event.target.value)}
              />
            </Field>
            <Field
              label={t('webhooks.form.description')}
              htmlFor="webhookDescription"
              hint={t('webhooks.form.descriptionHint')}
            >
              <Input
                id="webhookDescription"
                maxLength={200}
                value={description}
                onChange={(event) => setDescription(event.target.value)}
              />
            </Field>
          </div>
          <div className="flex flex-col gap-3">
            <div>
              <div className="text-sm font-medium text-neutral-800">{t('webhooks.form.eventTypes')}</div>
              <p className="text-xs text-neutral-500">{t('webhooks.form.eventTypesHint')}</p>
            </div>
            {eventTypes.isPending && <LoadingState />}
            {eventTypes.isError && <ErrorState of={eventTypes} />}
            {eventTypes.isSuccess && groups.length === 0 && (
              <p className="text-sm text-neutral-600">{t('webhooks.form.noEventTypes')}</p>
            )}
            {groups.map((group) => (
              <fieldset key={group.topic} className="rounded-md border border-neutral-200 px-4 pt-2 pb-4">
                <legend className="px-1 text-sm font-medium text-neutral-900">
                  {t(`webhooks.topics.${topicGroup(group.topic)}`)}
                  <span className="ml-2 font-mono text-xs font-normal text-neutral-500">{group.topic}</span>
                </legend>
                <div className="flex gap-1">
                  <Button size="sm" variant="ghost" onClick={() => setAll(group.types, true)}>
                    {t('webhooks.form.selectAll')}
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setAll(group.types, false)}>
                    {t('webhooks.form.selectNone')}
                  </Button>
                </div>
                <div className="mt-2 grid gap-x-6 gap-y-2 sm:grid-cols-2">
                  {group.types.map((item) => (
                    <label
                      key={item.type}
                      htmlFor={`eventType-${item.type}`}
                      className="flex items-start gap-2 text-sm text-neutral-800"
                    >
                      <input
                        id={`eventType-${item.type}`}
                        type="checkbox"
                        className="mt-0.5 size-4 shrink-0 accent-accent-600"
                        checked={selected.has(item.type)}
                        onChange={() => toggle(item.type)}
                      />
                      <span className="min-w-0">
                        <span className="block">{eventTypeName(t, item.type)}</span>
                        <span className="block font-mono text-xs text-neutral-500">
                          {t('webhooks.form.typeAndVersion', { type: item.type, version: item.version })}
                        </span>
                      </span>
                    </label>
                  ))}
                </div>
              </fieldset>
            ))}
          </div>
          {create.isError && <ErrorState of={create} />}
          <div className="flex items-center gap-3">
            <Button type="submit" disabled={create.isPending || !ready}>
              {create.isPending ? t('webhooks.form.submitting') : t('webhooks.form.submit')}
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
