import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Identifier } from '@/components/identifier'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ChevronDown, ChevronRight, Webhook } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CopyButton } from '@/components/copy-button'
import { DetailList } from '@/components/detail-list'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { cn } from '@/lib/cn'
import { formatDateTime } from '@/lib/format'
import { queryKeys, useSimulatorWebhookReceived, useSimulatorWebhookReceivers } from '@/lib/queries'
import { simulator } from '@/lib/simulator'
import type { SimWebhookReceived, SimWebhookReceiver } from '@/lib/types'
import { eventTypeName, prettyJson } from '@/lib/webhooks'

/** A receiver's name, as the simulator takes it: 3 to 40 lowercase letters, digits or hyphens, starting and ending with a letter or a digit. */
const RECEIVER_NAME = /^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$/

/** Longer than the 5 seconds the ledger waits for a webhook's answer, so that a slow answer counts as none. */
const DEFAULT_SLOW_SECONDS = 10

const RECEIVERS_KEY = [...queryKeys.simulator, 'webhook-receivers'] as const

/**
 * A fault's button says what it will do, with its figures, and in Spanish that is longer than a narrow window: its words
 * go onto a second line rather than out of the window.
 */
const WRAPS = 'h-auto min-h-9 shrink py-2 text-center whitespace-normal'

interface FaultsBody {
  failNext?: number
  slowNext?: number
  slowSeconds?: number
}

/** A whole number of at least one, as typed in a number input; anything else is null. */
function positiveWhole(text: string): number | null {
  const trimmed = text.trim()
  if (!/^\d{1,4}$/.test(trimmed)) {
    return null
  }
  const value = Number.parseInt(trimmed, 10)
  return value >= 1 ? value : null
}

/**
 * The simulator's test receivers for the ledger's webhooks: each one's address to give the ledger, its secret to check
 * signatures with, and its two faults (answering 500, and answering after the ledger's time limit); and what they received,
 * with the signature check and the answer given. Everything here is synthetic and local.
 */
export function SimulatorWebhookReceiverSection() {
  const { t } = useTranslation()
  const receivers = useSimulatorWebhookReceivers()
  const items = receivers.data?.items ?? []
  return (
    <section className="flex flex-col gap-6" aria-labelledby="webhookReceiver">
      <div>
        <h2 id="webhookReceiver" className="flex items-center gap-2 text-lg font-semibold text-neutral-900">
          <Webhook className="size-5" aria-hidden />
          {t('simulator.webhookReceiver.title')}
        </h2>
        <p className="mt-1 text-sm text-neutral-600">{t('simulator.webhookReceiver.description')}</p>
      </div>
      <Card>
        <CardHeader
          title={t('simulator.webhookReceiver.receivers.title')}
          description={t('simulator.webhookReceiver.receivers.hint')}
        />
        <CardBody className="flex flex-col gap-4">
          {receivers.isPending && <LoadingState />}
          {receivers.isError && <ErrorState of={receivers} />}
          {receivers.isSuccess && items.length === 0 && (
            <p className="text-sm text-neutral-600">{t('simulator.webhookReceiver.receivers.none')}</p>
          )}
          {items.map((receiver) => (
            <ReceiverPanel key={receiver.name} receiver={receiver} />
          ))}
          <NewReceiver />
        </CardBody>
      </Card>
      <Received receivers={items} />
    </section>
  )
}

/** One receiver: its address, whether it has a secret and how to set or replace it, and its two faults one click away. */
function ReceiverPanel({ receiver }: { receiver: SimWebhookReceiver }) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const [secret, setSecret] = useState('')
  const [failCount, setFailCount] = useState('3')
  const [slowCount, setSlowCount] = useState('1')
  const [slowSeconds, setSlowSeconds] = useState(String(DEFAULT_SLOW_SECONDS))
  const refresh = () => queryClient.invalidateQueries({ queryKey: RECEIVERS_KEY })
  const path = `/webhook-receivers/${encodeURIComponent(receiver.name)}`

  const saveSecret = useMutation({
    mutationFn: () => simulator<SimWebhookReceiver>(path, { method: 'PUT', body: { secret } }),
    onSuccess: () => setSecret(''),
    onSettled: refresh,
  })
  const saveFaults = useMutation({
    mutationFn: (body: FaultsBody) => simulator<SimWebhookReceiver>(`${path}/faults`, { method: 'PUT', body }),
    onSettled: refresh,
  })

  const fail = positiveWhole(failCount)
  const slow = positiveWhole(slowCount)
  const seconds = positiveWhole(slowSeconds)
  const id = `receiver-${receiver.name}`

  return (
    <div className="flex flex-col gap-4 rounded-md border border-neutral-200 p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="font-mono text-sm font-medium text-neutral-900">{receiver.name}</div>
          <div className="mt-1 flex flex-wrap items-center gap-2">
            <span className="font-mono text-xs break-all text-neutral-700">{receiver.url}</span>
            <CopyButton text={receiver.url} label={t('simulator.webhookReceiver.receivers.copyUrl')} />
          </div>
        </div>
        <div className="text-right text-xs text-neutral-500">
          <div>{t('simulator.webhookReceiver.receivers.received', { count: receiver.received })}</div>
          <div>
            {!receiver.secretSet
              ? t('simulator.webhookReceiver.receivers.noSecret')
              : receiver.secretUpdatedAt === null
                ? t('simulator.webhookReceiver.receivers.secretSetUndated')
                : t('simulator.webhookReceiver.receivers.secretSet', {
                    date: formatDateTime(receiver.secretUpdatedAt, i18n.language),
                  })}
          </div>
        </div>
      </div>
      <form
        className="flex flex-wrap items-end gap-3"
        onSubmit={(event) => {
          event.preventDefault()
          if (secret !== '') {
            saveSecret.mutate()
          }
        }}
      >
        <div className="min-w-56 flex-1">
          <Field
            label={
              receiver.secretSet
                ? t('simulator.webhookReceiver.receivers.newSecret')
                : t('simulator.webhookReceiver.receivers.secret')
            }
            htmlFor={`${id}-secret`}
            hint={t('simulator.webhookReceiver.receivers.secretHint')}
          >
            <Input
              id={`${id}-secret`}
              type="password"
              autoComplete="new-password"
              value={secret}
              onChange={(event) => setSecret(event.target.value)}
            />
          </Field>
        </div>
        <Button type="submit" variant="secondary" disabled={saveSecret.isPending || secret === ''}>
          {saveSecret.isPending
            ? t('simulator.webhookReceiver.receivers.saving')
            : receiver.secretSet
              ? t('simulator.webhookReceiver.receivers.replaceSecret')
              : t('simulator.webhookReceiver.receivers.setSecret')}
        </Button>
      </form>
      {saveSecret.isError && <ErrorState of={saveSecret} />}
      {saveSecret.isSuccess && <Alert tone="success">{t('simulator.webhookReceiver.receivers.secretSaved')}</Alert>}
      <div className="grid gap-4 border-t border-neutral-100 pt-4 lg:grid-cols-2">
        <div className="flex flex-col gap-2">
          <div>
            <div className="text-sm font-medium text-neutral-900">
              {t('simulator.webhookReceiver.receivers.fail.title')}
            </div>
            <div className="text-xs text-neutral-500">{t('simulator.webhookReceiver.receivers.fail.hint')}</div>
          </div>
          <p className={cn('text-xs', receiver.failNext > 0 ? 'text-amber-700' : 'text-neutral-500')}>
            {receiver.failNext > 0
              ? t('simulator.webhookReceiver.receivers.fail.on', { count: receiver.failNext })
              : t('simulator.webhookReceiver.receivers.fail.off')}
          </p>
          <div className="flex flex-wrap items-end gap-2">
            <div className="w-28">
              <Field label={t('simulator.webhookReceiver.receivers.fail.count')} htmlFor={`${id}-fail`}>
                <Input
                  id={`${id}-fail`}
                  type="number"
                  min={1}
                  max={100}
                  step={1}
                  inputMode="numeric"
                  value={failCount}
                  onChange={(event) => setFailCount(event.target.value)}
                />
              </Field>
            </div>
            <Button
              variant="secondary"
              className={WRAPS}
              disabled={saveFaults.isPending || fail === null}
              onClick={() => {
                if (fail !== null) saveFaults.mutate({ failNext: fail })
              }}
            >
              {t('simulator.webhookReceiver.receivers.fail.apply', { count: fail ?? 0 })}
            </Button>
            {receiver.failNext > 0 && (
              <Button
                variant="ghost"
                disabled={saveFaults.isPending}
                onClick={() => saveFaults.mutate({ failNext: 0 })}
              >
                {t('simulator.webhookReceiver.receivers.switchOff')}
              </Button>
            )}
          </div>
        </div>
        <div className="flex flex-col gap-2">
          <div>
            <div className="text-sm font-medium text-neutral-900">
              {t('simulator.webhookReceiver.receivers.slow.title')}
            </div>
            <div className="text-xs text-neutral-500">{t('simulator.webhookReceiver.receivers.slow.hint')}</div>
          </div>
          <p className={cn('text-xs', receiver.slowNext > 0 ? 'text-amber-700' : 'text-neutral-500')}>
            {receiver.slowNext > 0
              ? t('simulator.webhookReceiver.receivers.slow.on', {
                  count: receiver.slowNext,
                  seconds: receiver.slowSeconds,
                })
              : t('simulator.webhookReceiver.receivers.slow.off')}
          </p>
          <div className="flex flex-wrap items-end gap-2">
            <div className="w-28">
              <Field label={t('simulator.webhookReceiver.receivers.slow.count')} htmlFor={`${id}-slow`}>
                <Input
                  id={`${id}-slow`}
                  type="number"
                  min={1}
                  max={100}
                  step={1}
                  inputMode="numeric"
                  value={slowCount}
                  onChange={(event) => setSlowCount(event.target.value)}
                />
              </Field>
            </div>
            <div className="w-28">
              <Field label={t('simulator.webhookReceiver.receivers.slow.seconds')} htmlFor={`${id}-seconds`}>
                <Input
                  id={`${id}-seconds`}
                  type="number"
                  min={1}
                  max={120}
                  step={1}
                  inputMode="numeric"
                  value={slowSeconds}
                  onChange={(event) => setSlowSeconds(event.target.value)}
                />
              </Field>
            </div>
            <Button
              variant="secondary"
              className={WRAPS}
              disabled={saveFaults.isPending || slow === null || seconds === null}
              onClick={() => {
                if (slow !== null && seconds !== null) saveFaults.mutate({ slowNext: slow, slowSeconds: seconds })
              }}
            >
              {t('simulator.webhookReceiver.receivers.slow.apply', { count: slow ?? 0, seconds: seconds ?? 0 })}
            </Button>
            {receiver.slowNext > 0 && (
              <Button
                variant="ghost"
                disabled={saveFaults.isPending}
                onClick={() => saveFaults.mutate({ slowNext: 0 })}
              >
                {t('simulator.webhookReceiver.receivers.switchOff')}
              </Button>
            )}
          </div>
        </div>
      </div>
      {saveFaults.isError && <ErrorState of={saveFaults} />}
    </div>
  )
}

/** A new receiver, by name and secret; a name in use already only replaces that receiver's secret. */
function NewReceiver() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const [secret, setSecret] = useState('')
  const [added, setAdded] = useState<string | null>(null)
  const valid = RECEIVER_NAME.test(name)
  const add = useMutation({
    mutationFn: () =>
      simulator<SimWebhookReceiver>(`/webhook-receivers/${encodeURIComponent(name)}`, {
        method: 'PUT',
        body: { secret },
      }),
    onSuccess: (receiver) => {
      setAdded(receiver.name)
      setName('')
      setSecret('')
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: RECEIVERS_KEY }),
  })

  return (
    <form
      className="flex flex-col gap-3 border-t border-neutral-100 pt-4"
      onSubmit={(event) => {
        event.preventDefault()
        if (valid && secret !== '') {
          setAdded(null)
          add.mutate()
        }
      }}
    >
      <div>
        <h3 className="text-sm font-semibold text-neutral-900">{t('simulator.webhookReceiver.add.title')}</h3>
        <p className="mt-0.5 text-xs text-neutral-500">{t('simulator.webhookReceiver.add.hint')}</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-56">
          <Field
            label={t('simulator.webhookReceiver.add.name')}
            htmlFor="newReceiverName"
            hint={t('simulator.webhookReceiver.add.nameHint')}
          >
            <Input
              id="newReceiverName"
              maxLength={40}
              autoComplete="off"
              spellCheck={false}
              aria-invalid={name !== '' && !valid}
              className={cn('font-mono', name !== '' && !valid && 'border-red-400')}
              value={name}
              onChange={(event) => setName(event.target.value.toLowerCase())}
            />
          </Field>
        </div>
        <div className="min-w-56 flex-1">
          <Field
            label={t('simulator.webhookReceiver.add.secret')}
            htmlFor="newReceiverSecret"
            hint={t('simulator.webhookReceiver.add.secretHint')}
          >
            <Input
              id="newReceiverSecret"
              type="password"
              autoComplete="new-password"
              value={secret}
              onChange={(event) => setSecret(event.target.value)}
            />
          </Field>
        </div>
        <Button type="submit" disabled={add.isPending || !valid || secret === ''}>
          {add.isPending ? t('simulator.webhookReceiver.add.submitting') : t('simulator.webhookReceiver.add.submit')}
        </Button>
      </div>
      {add.isError && <ErrorState of={add} />}
      {added !== null && <Alert tone="success">{t('simulator.webhookReceiver.add.added', { name: added })}</Alert>}
    </form>
  )
}

/** What the receivers took, newest first, of one receiver or of all; each row opens its headers and its body. */
function Received({ receivers }: { receivers: readonly SimWebhookReceiver[] }) {
  const { t } = useTranslation()
  const [receiver, setReceiver] = useState('')
  const received = useSimulatorWebhookReceived(receiver)
  const items = received.data?.items ?? []
  return (
    <Card>
      <CardHeader
        title={t('simulator.webhookReceiver.received.title')}
        description={t('simulator.webhookReceiver.received.hint')}
      />
      <CardBody className="flex flex-col gap-4">
        <div className="w-56">
          <Field label={t('simulator.webhookReceiver.received.receiver')} htmlFor="receivedBy">
            <Select id="receivedBy" value={receiver} onChange={(event) => setReceiver(event.target.value)}>
              <option value="">{t('simulator.webhookReceiver.received.all')}</option>
              {receivers.map((item) => (
                <option key={item.name} value={item.name}>
                  {item.name}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        {received.isError && <ErrorState of={received} />}
        {received.isSuccess && items.length === 0 && (
          <p className="text-sm text-neutral-600">{t('simulator.webhookReceiver.received.empty')}</p>
        )}
      </CardBody>
      {items.length > 0 && (
        <DataTable label={t('simulator.webhookReceiver.received.title')}>
          <thead className="border-y border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="w-10 py-2 pl-6">
                <span className="sr-only">{t('simulator.webhookReceiver.received.columns.body')}</span>
              </th>
              <th scope="col" className="py-2 pr-4 pl-2 font-medium">
                {t('simulator.webhookReceiver.received.columns.receivedAt')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.webhookReceiver.received.columns.receiver')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.webhookReceiver.received.columns.event')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.webhookReceiver.received.columns.eventId')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.webhookReceiver.received.columns.signature')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('simulator.webhookReceiver.received.columns.answered')}
              </th>
              <th scope="col" className="py-2 pr-6 text-right font-medium">
                {t('simulator.webhookReceiver.received.columns.delay')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((item) => (
              <ReceivedRows key={item.id} item={item} />
            ))}
          </tbody>
        </DataTable>
      )}
    </Card>
  )
}

function ReceivedRows({ item }: { item: SimWebhookReceived }) {
  const { t, i18n } = useTranslation()
  const [open, setOpen] = useState(false)
  const at = formatDateTime(item.receivedAt, i18n.language)
  const answeredOk = item.answeredStatus >= 200 && item.answeredStatus < 300
  return (
    <>
      <tr>
        <td className="py-2.5 pl-6 align-top">
          <button
            type="button"
            aria-expanded={open}
            aria-label={t(
              open ? 'simulator.webhookReceiver.received.hide' : 'simulator.webhookReceiver.received.show',
              { date: at },
            )}
            onClick={() => setOpen((current) => !current)}
            className="rounded p-0.5 text-neutral-500 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-accent-600"
          >
            {open ? <ChevronDown className="size-4" aria-hidden /> : <ChevronRight className="size-4" aria-hidden />}
          </button>
        </td>
        <td className="py-2.5 pr-4 pl-2 whitespace-nowrap text-neutral-600">{at}</td>
        <td className="py-2.5 pr-4 font-mono text-xs">{item.receiver}</td>
        <td className="py-2.5 pr-4">
          {item.eventType === null ? (
            <span className="text-neutral-500">{t('simulator.webhookReceiver.received.notStated')}</span>
          ) : (
            <>
              <div className="text-neutral-900">{eventTypeName(t, item.eventType)}</div>
              <code className="block text-xs text-neutral-500">{item.eventType}</code>
            </>
          )}
        </td>
        <td className="py-2.5 pr-4">
          {item.eventId === null ? (
            <span className="text-neutral-500">{t('simulator.webhookReceiver.received.notStated')}</span>
          ) : (
            <span className="font-mono text-xs break-all text-neutral-700">{item.eventId}</span>
          )}
        </td>
        <td className="py-2.5 pr-4">
          <SignatureBadge valid={item.signatureValid} />
        </td>
        <td className={cn('py-2.5 pr-4 text-right tabular-nums', answeredOk ? 'text-emerald-700' : 'text-red-700')}>
          {item.answeredStatus}
        </td>
        <td className="py-2.5 pr-6 text-right whitespace-nowrap text-neutral-600 tabular-nums">
          {item.delayedMs > 0
            ? t('simulator.webhookReceiver.received.delay', { value: item.delayedMs })
            : t('simulator.webhookReceiver.received.noDelay')}
        </td>
      </tr>
      {open && (
        <tr>
          <td colSpan={8} className="bg-neutral-50 px-6 py-4">
            <div className="flex flex-col gap-3">
              <DetailList
                items={[
                  {
                    label: t('simulator.webhookReceiver.received.timestamp'),
                    value:
                      item.timestamp === null ? (
                        t('simulator.webhookReceiver.received.notStated')
                      ) : (
                        <span className="font-mono text-xs break-all">{item.timestamp}</span>
                      ),
                  },
                  {
                    label: t('simulator.webhookReceiver.received.signatureHeader'),
                    value:
                      item.signature === null ? (
                        t('simulator.webhookReceiver.received.notStated')
                      ) : (
                        <span className="font-mono text-xs break-all">{item.signature}</span>
                      ),
                  },
                  { label: t('simulator.webhookReceiver.received.identifier'), value: <Identifier value={item.id} /> },
                ]}
              />
              <div>
                <div className="text-xs text-neutral-500">{t('simulator.webhookReceiver.received.body')}</div>
                <pre className="mt-1 max-h-96 overflow-auto rounded-md border border-neutral-200 bg-white p-3 font-mono text-xs break-all whitespace-pre-wrap text-neutral-800">
                  {prettyJson(item.body)}
                </pre>
              </div>
            </div>
          </td>
        </tr>
      )}
    </>
  )
}

/** The receiver's check of a delivery's signature: valid, invalid, or not made because it had no secret. */
function SignatureBadge({ valid }: { valid: boolean | null }) {
  const { t } = useTranslation()
  if (valid === null) {
    return <Badge>{t('simulator.webhookReceiver.signatures.noSecret')}</Badge>
  }
  return valid ? (
    <Badge className="border-emerald-200 bg-emerald-50 text-emerald-800">
      {t('simulator.webhookReceiver.signatures.valid')}
    </Badge>
  ) : (
    <Badge className="border-red-200 bg-red-50 text-red-800">{t('simulator.webhookReceiver.signatures.invalid')}</Badge>
  )
}
