import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Identifier } from '@/components/identifier'
import { DateTime } from '@/components/date-time'
import { LoadMore } from '@/components/ui/load-more'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, Ban, ChevronDown, ChevronRight, KeyRound, Pause, Play, Send } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { WebhookSecretAlert } from '@/components/webhook-secret'
import { WebhookDeliveryStatusBadge, WebhookStatusBadge } from '@/components/webhook-status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { queryKeys, useMembers, useWebhook, useWebhookDeliveries, useWebhookDelivery } from '@/lib/queries'
import {
  WEBHOOK_DELIVERY_STATUSES,
  type Organization,
  type Webhook,
  type WebhookDelivery,
  type WebhookDeliveryDetail,
  type WebhookDeliveryStatus,
} from '@/lib/types'
import { systemText } from '@/lib/system-texts'
import { eventTypeName, prettyJson } from '@/lib/webhooks'

type StatusAction = 'pause' | 'resume' | 'disable'

/**
 * One webhook: its address, its event types and its status with the reason, and, for those who manage webhooks, pausing,
 * resuming, disabling and rotating its secret, whose new value is shown once. Below, its deliveries, each with its attempts
 * and its event, and a resend while the webhook is active.
 */
export function WebhookPage() {
  const { webhookId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <WebhookDetail key={`${active.id}/${webhookId}`} organization={active} webhookId={webhookId} />
}

function WebhookDetail({ organization, webhookId }: { organization: Organization; webhookId: string }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const webhook = useWebhook(organization.id, webhookId)
  const members = useMembers(organization.id)
  const canManage = organization.permissions.includes('webhooks.manage')
  const rotation = useIdempotencyKey()
  const [rotatedSecret, setRotatedSecret] = useState<string | null>(null)

  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.webhooks(organization.id) })
  const changeStatus = useMutation({
    mutationFn: (action: StatusAction) =>
      api<Webhook>(`/webhooks/${encodeURIComponent(webhookId)}/${action}`, {
        method: 'POST',
        organizationId: organization.id,
      }),
    onSettled: refresh,
  })
  const rotate = useMutation({
    mutationFn: () =>
      api<Webhook>(`/webhooks/${encodeURIComponent(webhookId)}/secret`, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: rotation.keyFor({ rotate: webhookId }),
      }),
    onSuccess: (answer) => {
      rotation.renew()
      setRotatedSecret(answer.secret ?? null)
    },
    onSettled: refresh,
  })
  const busy = changeStatus.isPending || rotate.isPending
  const changing = (action: StatusAction) => changeStatus.isPending && changeStatus.variables === action
  const error = changeStatus.error ?? rotate.error

  const back = (
    <Link to="/webhooks" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('webhook.back')}
    </Link>
  )

  if (webhook.isPending) {
    return <LoadingState />
  }
  if (webhook.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={webhook} />
      </div>
    )
  }

  const data = webhook.data
  const when = (iso: string) => formatDateTime(iso, i18n.language)
  const who = (userId: string) => actorName(t, members.data?.items, userId)
  const reason = data.status === 'disabled' && data.disabledReason !== null ? data.disabledReason : undefined

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={data.description.trim() === '' ? t('webhooks.untitled') : data.description}
          description={t('webhook.subtitle', { date: when(data.createdAt) })}
        />
        <div className="flex flex-wrap items-center justify-end gap-2">
          <WebhookStatusBadge status={data.status} />
          {canManage && data.status === 'active' && (
            <Button variant="secondary" disabled={busy} onClick={() => changeStatus.mutate('pause')}>
              <Pause className="size-4" aria-hidden />
              {changing('pause') ? t('webhook.pausing') : t('webhook.pause')}
            </Button>
          )}
          {canManage && data.status !== 'active' && (
            <Button variant="secondary" disabled={busy} onClick={() => changeStatus.mutate('resume')}>
              <Play className="size-4" aria-hidden />
              {changing('resume') ? t('webhook.resuming') : t('webhook.resume')}
            </Button>
          )}
          {canManage && data.status !== 'disabled' && (
            <Button
              variant="secondary"
              disabled={busy}
              onClick={handler(async () => {
                if (await confirm(t('webhook.disableConfirm'))) {
                  changeStatus.mutate('disable')
                }
              })}
            >
              <Ban className="size-4" aria-hidden />
              {changing('disable') ? t('webhook.disabling') : t('webhook.disable')}
            </Button>
          )}
          {canManage && (
            <Button
              variant="secondary"
              disabled={busy}
              onClick={handler(async () => {
                if (await confirm(t('webhook.rotateConfirm'))) {
                  setRotatedSecret(null)
                  rotate.mutate()
                }
              })}
            >
              <KeyRound className="size-4" aria-hidden />
              {rotate.isPending ? t('webhook.rotating') : t('webhook.rotate')}
            </Button>
          )}
        </div>
      </div>
      {error !== null && (
        <div className="mt-4">
          <ErrorState error={error} />
        </div>
      )}
      {rotatedSecret !== null && (
        <div className="mt-4">
          <WebhookSecretAlert secret={rotatedSecret} rotated />
        </div>
      )}
      <div className="mt-4">
        <Alert tone={data.status === 'active' ? 'info' : 'warning'}>
          {t(`webhookStatusNotes.${data.status}`, { context: reason })}
        </Alert>
      </div>
      <div className="mt-8 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('webhook.details')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('webhook.url'), value: <Identifier value={data.url} /> },
                {
                  label: t('webhook.description'),
                  value: data.description.trim() === '' ? t('webhook.noDescription') : data.description,
                },
                {
                  label: t('webhook.status'),
                  value: (
                    <span className="flex flex-wrap items-center gap-1.5">
                      <WebhookStatusBadge status={data.status} />
                      {reason !== undefined && (
                        <span className="text-xs text-neutral-500">{t(`webhookDisabledReasons.${reason}`)}</span>
                      )}
                    </span>
                  ),
                },
                {
                  label: t('webhook.statusChanged'),
                  value: t('webhook.byWhom', { date: when(data.statusChangedAt), name: who(data.statusChangedBy) }),
                },
                {
                  label: t('webhook.failures'),
                  value: <span className="tabular-nums">{data.consecutiveFailures}</span>,
                },
                { label: t('webhook.secretRotatedAt'), value: when(data.secretRotatedAt) },
                {
                  label: t('webhook.created'),
                  value: t('webhook.byWhom', { date: when(data.createdAt), name: who(data.createdBy) }),
                },
                { label: t('webhook.identifier'), value: <Identifier value={data.id} /> },
              ]}
            />
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('webhook.eventTypes')} description={t('webhook.eventTypesHint')} />
          <CardBody>
            <ul className="divide-y divide-neutral-100 text-sm">
              {data.eventTypes.map((type) => (
                <li key={type} className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5 py-2">
                  <span className="text-neutral-900">{eventTypeName(t, type)}</span>
                  <span className="font-mono text-xs text-neutral-500">{type}</span>
                </li>
              ))}
            </ul>
          </CardBody>
        </Card>
      </div>
      <Deliveries organization={organization} webhook={data} />
    </div>
  )
}

/** The webhook's deliveries, newest first, filtered by status; each row opens its attempts and its event. */
function Deliveries({ organization, webhook }: { organization: Organization; webhook: Webhook }) {
  const { t } = useTranslation()
  const [status, setStatus] = useState<WebhookDeliveryStatus | ''>('')
  const deliveries = useWebhookDeliveries(organization.id, webhook.id, status)
  const items = deliveries.data?.pages.flatMap((page) => page.items) ?? []

  return (
    <Card className="mt-6">
      <CardHeader title={t('webhook.deliveries.title')} description={t('webhook.deliveries.hint')} />
      <CardBody className="flex flex-col gap-4">
        <p className="text-sm text-neutral-600">{t('webhooks.deliveryNote')}</p>
        <div className="w-44">
          <Field label={t('webhook.deliveries.status')} htmlFor="deliveryStatus">
            <Select
              id="deliveryStatus"
              value={status}
              onChange={(event) => setStatus(event.target.value as WebhookDeliveryStatus | '')}
            >
              <option value="">{t('webhook.deliveries.all')}</option>
              {WEBHOOK_DELIVERY_STATUSES.map((option) => (
                <option key={option} value={option}>
                  {t(`webhookDeliveryStatuses.${option}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        {deliveries.isPending && <LoadingState />}
        {deliveries.isError && <ErrorState of={deliveries} />}
        {deliveries.isSuccess && items.length === 0 && (
          <p className="text-sm text-neutral-600">
            {status === '' ? t('webhook.deliveries.emptyAll') : t('webhook.deliveries.empty')}
          </p>
        )}
      </CardBody>
      {items.length > 0 && (
        <>
          <DataTable label={t('webhook.deliveries.title')}>
            <thead className="border-y border-neutral-200 text-xs text-neutral-500">
              <tr>
                <th scope="col" className="w-10 py-2 pl-6">
                  <span className="sr-only">{t('webhook.deliveries.columns.details')}</span>
                </th>
                <th scope="col" className="py-2 pr-4 pl-2 font-medium">
                  {t('webhook.deliveries.columns.event')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('webhook.deliveries.columns.occurredAt')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('webhook.deliveries.columns.status')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('webhook.deliveries.columns.attempts')}
                </th>
                <th scope="col" className="py-2 pr-6 font-medium">
                  {t('webhook.deliveries.columns.progress')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {items.map((delivery) => (
                <DeliveryRows key={delivery.id} organization={organization} webhook={webhook} delivery={delivery} />
              ))}
            </tbody>
          </DataTable>
          <div className="flex items-center gap-4 border-t border-neutral-200 px-6 py-3">
            <LoadMore
              hasNextPage={deliveries.hasNextPage}
              isFetchingNextPage={deliveries.isFetchingNextPage}
              fetchNextPage={deliveries.fetchNextPage}
              shown={items.length}
            />
          </div>
        </>
      )}
    </Card>
  )
}

/** Where a delivery stands: delivered or failed when it ended, or when it is tried next while it is pending. */
function progressText(t: ReturnType<typeof useTranslation>['t'], language: string, delivery: WebhookDelivery): string {
  if (delivery.status === 'delivered' && delivery.deliveredAt !== null) {
    return t('webhook.deliveries.deliveredAt', { date: formatDateTime(delivery.deliveredAt, language) })
  }
  if (delivery.status === 'failed' && delivery.failedAt !== null) {
    return t('webhook.deliveries.failedAt', { date: formatDateTime(delivery.failedAt, language) })
  }
  if (delivery.status === 'pending' && delivery.nextAttemptAt !== null) {
    return t('webhook.deliveries.nextAt', { date: formatDateTime(delivery.nextAttemptAt, language) })
  }
  return delivery.status === 'pending' ? t('webhook.deliveries.waiting') : ''
}

function DeliveryRows({
  organization,
  webhook,
  delivery,
}: {
  organization: Organization
  webhook: Webhook
  delivery: WebhookDelivery
}) {
  const { t, i18n } = useTranslation()
  const [open, setOpen] = useState(false)
  const name = eventTypeName(t, delivery.eventType)
  return (
    <>
      <tr>
        <td className="py-2.5 pl-6 align-top">
          <button
            type="button"
            aria-expanded={open}
            aria-label={t(open ? 'webhook.deliveries.hide' : 'webhook.deliveries.show', { type: name })}
            onClick={() => setOpen((current) => !current)}
            className="rounded p-0.5 text-neutral-500 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-accent-600"
          >
            {open ? <ChevronDown className="size-4" aria-hidden /> : <ChevronRight className="size-4" aria-hidden />}
          </button>
        </td>
        <td className="py-2.5 pr-4 pl-2">
          <div className="text-neutral-900">{name}</div>
          <code className="block text-xs text-neutral-500">{delivery.eventType}</code>
        </td>
        <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">
          <DateTime value={delivery.eventOccurredAt} />
        </td>
        <td className="py-2.5 pr-4">
          <WebhookDeliveryStatusBadge status={delivery.status} />
        </td>
        <td className="py-2.5 pr-4 text-right tabular-nums">{delivery.attemptCount}</td>
        <td className="py-2.5 pr-6 text-xs text-neutral-600">{progressText(t, i18n.language, delivery)}</td>
      </tr>
      {open && (
        <tr>
          <td colSpan={6} className="bg-neutral-50 px-6 py-4">
            <DeliveryDetail organization={organization} webhook={webhook} deliveryId={delivery.id} />
          </td>
        </tr>
      )}
    </>
  )
}

/**
 * A delivery's attempts and the event it carries, and a resend for those who manage webhooks while the webhook is active.
 * The idempotency key covers every retry of one resend.
 */
function DeliveryDetail({
  organization,
  webhook,
  deliveryId,
}: {
  organization: Organization
  webhook: Webhook
  deliveryId: string
}) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const detail = useWebhookDelivery(organization.id, webhook.id, deliveryId)
  const canManage = organization.permissions.includes('webhooks.manage')
  const { keyFor, renew } = useIdempotencyKey()
  const [resent, setResent] = useState(false)
  const resend = useMutation({
    mutationFn: () =>
      api<WebhookDeliveryDetail>(
        `/webhooks/${encodeURIComponent(webhook.id)}/deliveries/${encodeURIComponent(deliveryId)}/resend`,
        {
          method: 'POST',
          organizationId: organization.id,
          idempotencyKey: keyFor({ resend: deliveryId }),
        },
      ),
    onSuccess: (answer) => {
      renew()
      setResent(true)
      queryClient.setQueryData(queryKeys.webhookDelivery(organization.id, webhook.id, deliveryId), answer)
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.webhook(organization.id, webhook.id) }),
  })

  if (detail.isPending) {
    return <LoadingState />
  }
  if (detail.isError) {
    return <ErrorState of={detail} />
  }

  const { delivery, attempts, event } = detail.data
  const when = (iso: string) => formatDateTime(iso, i18n.language)

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0 flex-1">
          <DetailList
            items={[
              { label: t('webhook.delivery.eventId'), value: <Identifier value={delivery.eventId} /> },
              { label: t('webhook.delivery.identifier'), value: <Identifier value={delivery.id} /> },
              ...(delivery.resendRequestedAt === null
                ? []
                : [{ label: t('webhook.delivery.resendRequestedAt'), value: when(delivery.resendRequestedAt) }]),
            ]}
          />
        </div>
        {canManage &&
          (webhook.status === 'active' ? (
            <Button
              variant="secondary"
              size="sm"
              disabled={resend.isPending}
              onClick={() => {
                setResent(false)
                resend.mutate()
              }}
            >
              <Send className="size-4" aria-hidden />
              {resend.isPending ? t('webhook.delivery.resending') : t('webhook.delivery.resend')}
            </Button>
          ) : (
            <p className="max-w-xs text-xs text-neutral-500">{t('webhook.delivery.resendInactive')}</p>
          ))}
      </div>
      {resend.isError && <ErrorState of={resend} />}
      {resent && <Alert tone="success">{t('webhook.delivery.resent')}</Alert>}
      <div>
        <h3 className="text-sm font-medium text-neutral-800">{t('webhook.delivery.attempts')}</h3>
        {attempts.length === 0 ? (
          <p className="mt-1 text-sm text-neutral-600">{t('webhook.delivery.noAttempts')}</p>
        ) : (
          <div className="mt-2 overflow-x-auto">
            <DataTable label={t('webhook.deliveries.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhook.delivery.attemptColumns.number')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhook.delivery.attemptColumns.startedAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('webhook.delivery.attemptColumns.duration')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhook.delivery.attemptColumns.statusCode')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('webhook.delivery.attemptColumns.outcome')}
                  </th>
                  <th scope="col" className="py-2 font-medium">
                    {t('webhook.delivery.attemptColumns.trigger')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-200">
                {attempts.map((attempt) => (
                  <tr key={attempt.number}>
                    <td className="py-2 pr-4 text-neutral-500 tabular-nums">{attempt.number}</td>
                    <td className="py-2 pr-4 whitespace-nowrap text-neutral-600">{when(attempt.startedAt)}</td>
                    <td className="py-2 pr-4 text-right whitespace-nowrap tabular-nums">
                      {attempt.durationMs === null
                        ? t('webhook.delivery.noDuration')
                        : t('webhook.delivery.duration', { value: attempt.durationMs })}
                    </td>
                    <td className="py-2 pr-4 tabular-nums">
                      {attempt.statusCode === null ? t('webhook.delivery.noStatusCode') : attempt.statusCode}
                    </td>
                    <td className="py-2 pr-4">
                      <div className={attempt.outcome === 'delivered' ? 'text-emerald-800' : 'text-red-800'}>
                        {t(`webhookAttemptOutcomes.${attempt.outcome}`)}
                      </div>
                      {attempt.error !== null && (
                        <div className="font-mono text-xs break-all text-neutral-500">
                          {systemText(t, attempt.error)}
                        </div>
                      )}
                    </td>
                    <td className="py-2 text-neutral-600">
                      {attempt.manual ? t('webhook.delivery.manual') : t('webhook.delivery.automatic')}
                    </td>
                  </tr>
                ))}
              </tbody>
            </DataTable>
          </div>
        )}
      </div>
      <div>
        <h3 className="text-sm font-medium text-neutral-800">{t('webhook.delivery.event')}</h3>
        <pre className="mt-2 max-h-96 overflow-auto rounded-md border border-neutral-200 bg-white p-3 font-mono text-xs break-all whitespace-pre-wrap text-neutral-800">
          {prettyJson(event)}
        </pre>
      </div>
    </div>
  )
}
