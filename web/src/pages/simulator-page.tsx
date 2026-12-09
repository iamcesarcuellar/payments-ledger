import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState } from '@/components/ui/states'
import { FlaskConical } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { DetailList } from '@/components/detail-list'
import { SimulatorBankSection } from '@/components/simulator-bank'
import { SimulatorSettlementSection } from '@/components/simulator-settlement'
import { SimulatorWebhookReceiverSection } from '@/components/simulator-webhook-receiver'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { handler } from '@/lib/handler'
import { formatMoney, parseAmount, toJsonAmount } from '@/lib/money'
import { keyTypeName } from '@/lib/payments'
import {
  queryKeys,
  useSimulatorDirectory,
  useSimulatorFaults,
  useSimulatorParticipants,
  useSimulatorPositions,
  useSimulatorReturns,
  useSimulatorTransfers,
} from '@/lib/queries'
import { simulator } from '@/lib/simulator'
import { systemText } from '@/lib/system-texts'
import {
  FAULT_MODES,
  KEY_TYPES,
  type FaultMode,
  type KeyType,
  type SimFault,
  type SimQrRead,
  type SimResolution,
  type SimTransfer,
} from '@/lib/types'

/** COP's minor unit: the simulated rail moves pesos only. */
const MINOR_UNITS = 2

/**
 * The simulated instant-payment rail and bank of the local stack: send a payment from its external participant, switch its
 * faults, and watch its transfers, returns and positions; close the bank's day, deposit into the organization's account
 * and watch the bank's files; and receive the ledger's webhooks with test receivers that answer as told. Everything here
 * is synthetic and local.
 */
export function SimulatorPage() {
  const { t } = useTranslation()
  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('simulator.title')} description={t('simulator.description')} />
        <Badge className="border-amber-200 bg-amber-50 text-amber-800">
          <FlaskConical className="mr-1 size-3.5" aria-hidden />
          {t('simulator.badge')}
        </Badge>
      </div>
      <div className="mt-4">
        <Alert>{t('simulator.notice')}</Alert>
      </div>
      <div className="mt-8 flex flex-col gap-6">
        <SendPayment />
        <Faults />
        <Transfers />
        <div className="grid gap-6 lg:grid-cols-2">
          <Positions />
          <Returns />
        </div>
        <Directory />
        <SimulatorSettlementSection />
        <SimulatorBankSection />
        <SimulatorWebhookReceiverSection />
      </div>
    </div>
  )
}

function money(t: ReturnType<typeof useTranslation>['t'], language: string, amount: number, currency: string) {
  return formatMoney(t, language, amount, currency, MINOR_UNITS)
}

/** A payment from the external participant: to a key, or to the content of a QR code, confirmed after the payee is seen. */
function SendPayment() {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const [mode, setMode] = useState<'key' | 'qr'>('key')
  const [keyType, setKeyType] = useState<KeyType>('mobile')
  const [keyValue, setKeyValue] = useState('')
  const [qr, setQr] = useState('')
  const [amountText, setAmountText] = useState('')
  const [payerName, setPayerName] = useState('')
  const [checked, setChecked] = useState<{ resolution: SimResolution | null; qr: SimQrRead | null } | null>(null)
  const [sentId, setSentId] = useState<string | null>(null)

  const check = useMutation({
    mutationFn: async () => {
      if (mode === 'key') {
        const params = new URLSearchParams({ type: keyType, value: keyValue.trim() })
        return { resolution: await simulator<SimResolution>(`/directory/resolve?${params.toString()}`), qr: null }
      }
      const read = await simulator<SimQrRead>('/qr-codes/read', { method: 'POST', body: { content: qr.trim() } })
      return { resolution: read.resolution, qr: read }
    },
    onSuccess: (result) => setChecked(result),
    onMutate: () => setChecked(null),
  })
  const dynamicAmount = checked?.qr?.initiation === 'dynamic' ? checked.qr.amount : null
  const amount = dynamicAmount !== null ? BigInt(dynamicAmount) : parseAmount(amountText, MINOR_UNITS)
  const send = useMutation({
    mutationFn: () =>
      simulator<SimTransfer>('/transfers', {
        method: 'POST',
        body: {
          key: mode === 'key' ? { type: keyType, value: keyValue.trim() } : undefined,
          qr: mode === 'qr' ? qr.trim() : undefined,
          amount: amount === null ? undefined : toJsonAmount(amount),
          payerName: payerName.trim() === '' ? undefined : payerName.trim(),
        },
      }),
    onSuccess: (transfer) => {
      setSentId(transfer.id)
      void queryClient.invalidateQueries({ queryKey: queryKeys.simulator })
    },
  })
  const payable =
    checked !== null && checked.resolution !== null && (checked.qr === null || checked.qr.valid) && amount !== null

  return (
    <Card>
      <CardHeader title={t('simulator.send.title')} description={t('simulator.send.hint')} />
      <CardBody className="flex flex-col gap-4">
        <div className="flex gap-2" role="group" aria-label={t('simulator.send.mode')}>
          {(['key', 'qr'] as const).map((option) => (
            <Button
              key={option}
              variant={mode === option ? 'primary' : 'secondary'}
              size="sm"
              onClick={() => {
                setMode(option)
                setChecked(null)
              }}
            >
              {t(`simulator.send.modes.${option}`)}
            </Button>
          ))}
        </div>
        {mode === 'key' ? (
          <div className="flex flex-wrap items-end gap-3">
            <div className="w-48">
              <Field label={t('simulator.send.keyType')} htmlFor="simKeyType">
                <Select
                  id="simKeyType"
                  value={keyType}
                  onChange={(event) => {
                    setKeyType(event.target.value as KeyType)
                    setChecked(null)
                  }}
                >
                  {KEY_TYPES.map((code) => (
                    <option key={code} value={code}>
                      {t(`keyTypes.${code}`)}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="min-w-64 flex-1">
              <Field label={t('simulator.send.keyValue')} htmlFor="simKeyValue">
                <Input
                  id="simKeyValue"
                  value={keyValue}
                  autoComplete="off"
                  onChange={(event) => {
                    setKeyValue(event.target.value)
                    setChecked(null)
                  }}
                />
              </Field>
            </div>
          </div>
        ) : (
          <Field label={t('simulator.send.qr')} htmlFor="simQr" hint={t('simulator.send.qrHint')}>
            <textarea
              id="simQr"
              value={qr}
              rows={3}
              onChange={(event) => {
                setQr(event.target.value)
                setChecked(null)
              }}
              className="w-full rounded-md border border-neutral-300 bg-white px-3 py-2 font-mono text-xs text-neutral-900 focus-visible:border-accent-600 focus-visible:outline-2 focus-visible:outline-accent-600/30"
            />
          </Field>
        )}
        <div>
          <Button
            variant="secondary"
            disabled={check.isPending || (mode === 'key' ? keyValue.trim() === '' : qr.trim() === '')}
            onClick={() => check.mutate()}
          >
            {t('simulator.send.check')}
          </Button>
        </div>
        {check.isError && <ErrorState of={check} />}
        {checked !== null && checked.qr !== null && !checked.qr.valid && (
          <Alert tone="error">{t(`simulator.qrProblems.${checked.qr.problem ?? 'format'}`)}</Alert>
        )}
        {checked !== null && checked.resolution === null && (checked.qr === null || checked.qr.valid) && (
          <Alert tone="error">{t('simulator.send.notResolved')}</Alert>
        )}
        {checked !== null && checked.resolution !== null && (
          <div className="rounded-md border border-neutral-200 bg-neutral-50 p-4">
            <DetailList
              items={[
                {
                  label: t('simulator.send.payee'),
                  value: <span className="font-medium">{checked.resolution.maskedName}</span>,
                },
                {
                  label: t('simulator.send.participant'),
                  value: t('simulator.send.participantValue', {
                    name: systemText(t, checked.resolution.participantName),
                    id: checked.resolution.participantId,
                  }),
                },
                {
                  label: t('simulator.send.key'),
                  value: `${keyTypeName(t, checked.resolution.type)} · ${checked.resolution.value}`,
                },
                ...(checked.qr === null
                  ? []
                  : [
                      {
                        label: t('simulator.send.qrKind'),
                        value: t(`simulator.qrKinds.${checked.qr.initiation ?? 'static'}`),
                      },
                      ...(checked.qr.reference === null
                        ? []
                        : [{ label: t('simulator.send.reference'), value: checked.qr.reference }]),
                    ]),
              ]}
            />
          </div>
        )}
        {checked !== null && checked.resolution !== null && (
          <div className="flex flex-wrap items-end gap-3">
            <div className="w-48">
              <Field
                label={t('simulator.send.amount')}
                htmlFor="simAmount"
                hint={dynamicAmount !== null ? t('simulator.send.amountFixed') : t('simulator.send.amountHint')}
              >
                <Input
                  id="simAmount"
                  inputMode="decimal"
                  value={dynamicAmount !== null ? money(t, i18n.language, dynamicAmount, 'COP') : amountText}
                  disabled={dynamicAmount !== null}
                  onChange={(event) => setAmountText(event.target.value)}
                />
              </Field>
            </div>
            <div className="min-w-56 flex-1">
              <Field label={t('simulator.send.payerName')} htmlFor="simPayer" hint={t('simulator.send.payerHint')}>
                <Input
                  id="simPayer"
                  value={payerName}
                  maxLength={140}
                  onChange={(event) => setPayerName(event.target.value)}
                />
              </Field>
            </div>
            <Button
              disabled={!payable || send.isPending}
              onClick={handler(async () => {
                if (
                  amount !== null &&
                  (await confirm(
                    t('simulator.send.confirm', {
                      amount: money(t, i18n.language, toJsonAmount(amount), 'COP'),
                      name: checked.resolution?.maskedName ?? '',
                    }),
                  ))
                ) {
                  send.mutate()
                }
              })}
            >
              {send.isPending ? t('simulator.send.sending') : t('simulator.send.submit')}
            </Button>
          </div>
        )}
        {send.isError && <ErrorState of={send} />}
        {sentId !== null && <SentTransfer transferId={sentId} />}
      </CardBody>
    </Card>
  )
}

/** The transfer just sent, asked for again every second until it ends. */
function SentTransfer({ transferId }: { transferId: string }) {
  const { t, i18n } = useTranslation()
  const transfer = useQuery({
    queryKey: [...queryKeys.simulator, 'transfer', transferId] as const,
    queryFn: () => simulator<SimTransfer>(`/transfers/${encodeURIComponent(transferId)}`),
    refetchInterval: (query) => (query.state.data?.status === 'pending' ? 1000 : false),
  })
  if (transfer.data === undefined) {
    return null
  }
  const data = transfer.data
  return (
    <Alert tone={data.status === 'settled' ? 'success' : data.status === 'rejected' ? 'error' : 'info'}>
      {t(`simulator.outcome.${data.status}`, {
        amount: money(t, i18n.language, data.amount, data.currency),
        reason: data.reason === null ? '' : t(`paymentReasons.${data.reason}`),
      })}
      {data.faults.length > 0 &&
        ` ${t('simulator.outcome.faults', { faults: data.faults.map((kind) => t(`faults.${kind}.name`)).join(', ') })}`}
    </Alert>
  )
}

/** The six faults, each off, for the next operation, or on until switched off. */
function Faults() {
  const { t } = useTranslation()
  const faults = useSimulatorFaults()
  return (
    <Card>
      <CardHeader title={t('simulator.faults.title')} description={t('simulator.faults.hint')} />
      <CardBody className="flex flex-col gap-3">
        {faults.isError && <ErrorState of={faults} />}
        {(faults.data?.items ?? []).map((fault) => (
          <FaultRow key={`${fault.kind}/${fault.updatedAt}`} fault={fault} />
        ))}
      </CardBody>
    </Card>
  )
}

function FaultRow({ fault }: { fault: SimFault }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [mode, setMode] = useState<FaultMode>(fault.mode)
  const [seconds, setSeconds] = useState(String(fault.seconds))
  const [copies, setCopies] = useState(String(fault.copies))
  const slow = fault.kind === 'slow_delivery' || fault.kind === 'slow_confirmation'
  const save = useMutation({
    mutationFn: () =>
      simulator<SimFault>(`/faults/${fault.kind}`, {
        method: 'PUT',
        body: {
          mode,
          seconds: slow ? Number.parseInt(seconds, 10) : undefined,
          copies: fault.kind === 'duplicate' ? Number.parseInt(copies, 10) : undefined,
        },
      }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: [...queryKeys.simulator, 'faults'] }),
  })
  const changed = mode !== fault.mode || seconds !== String(fault.seconds) || copies !== String(fault.copies)
  return (
    <div className="flex flex-wrap items-end gap-3 border-b border-neutral-100 pb-3 last:border-b-0">
      <div className="min-w-64 flex-1">
        <div className="text-sm font-medium text-neutral-900">{t(`faults.${fault.kind}.name`)}</div>
        <div className="text-xs text-neutral-500">{t(`faults.${fault.kind}.description`)}</div>
      </div>
      <div className="w-44">
        <Field label={t('simulator.faults.mode')} htmlFor={`fault-${fault.kind}`}>
          <Select
            id={`fault-${fault.kind}`}
            value={mode}
            onChange={(event) => setMode(event.target.value as FaultMode)}
          >
            {FAULT_MODES.map((option) => (
              <option key={option} value={option}>
                {t(`simulator.faults.modes.${option}`)}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      {slow && (
        <div className="w-28">
          <Field label={t('simulator.faults.seconds')} htmlFor={`fault-${fault.kind}-seconds`}>
            <Input
              id={`fault-${fault.kind}-seconds`}
              type="number"
              min={0}
              max={120}
              value={seconds}
              onChange={(event) => setSeconds(event.target.value)}
            />
          </Field>
        </div>
      )}
      {fault.kind === 'duplicate' && (
        <div className="w-28">
          <Field label={t('simulator.faults.copies')} htmlFor="fault-duplicate-copies">
            <Input
              id="fault-duplicate-copies"
              type="number"
              min={2}
              max={20}
              value={copies}
              onChange={(event) => setCopies(event.target.value)}
            />
          </Field>
        </div>
      )}
      <Button variant="secondary" disabled={!changed || save.isPending} onClick={() => save.mutate()}>
        {t('simulator.faults.save')}
      </Button>
      {save.isError && <ErrorState of={save} />}
    </div>
  )
}

function Transfers() {
  const { t, i18n } = useTranslation()
  const transfers = useSimulatorTransfers()
  const items = transfers.data?.items ?? []
  return (
    <Card>
      <CardHeader title={t('simulator.transfers.title')} description={t('simulator.transfers.hint')} />
      {transfers.isError && (
        <CardBody>
          <ErrorState of={transfers} />
        </CardBody>
      )}
      {items.length === 0 ? (
        <CardBody>
          <p className="text-sm text-neutral-600">{t('simulator.transfers.none')}</p>
        </CardBody>
      ) : (
        <DataTable label={t('simulator.transfers.title')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('simulator.transfers.acceptedAt')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.transfers.payee')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.transfers.channel')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.transfers.status')}
              </th>
              <th scope="col" className="py-2 pr-6 text-right font-medium">
                {t('simulator.transfers.amount')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((transfer) => (
              <tr key={transfer.id}>
                <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                  <DateTime value={transfer.acceptedAt} />
                </td>
                <td className="py-2.5 pr-4">
                  <div>{transfer.creditorMaskedName ?? t('simulator.transfers.unresolved')}</div>
                  <div className="text-xs text-neutral-500">{`${keyTypeName(t, transfer.keyType)} · ${transfer.keyValue}`}</div>
                </td>
                <td className="py-2.5 pr-4">{t(`simulator.channels.${transfer.channel}`)}</td>
                <td className="py-2.5 pr-4">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <Badge>{t(`simulator.transferStatuses.${transfer.status}`)}</Badge>
                    {transfer.reason !== null && (
                      <span className="text-xs text-neutral-500">{t(`paymentReasons.${transfer.reason}`)}</span>
                    )}
                    {transfer.faults.length > 0 && (
                      <span className="text-xs text-amber-700">
                        {transfer.faults.map((kind) => t(`faults.${kind}.name`)).join(', ')}
                      </span>
                    )}
                  </div>
                </td>
                <td className="py-2.5 pr-6 text-right tabular-nums">
                  {money(t, i18n.language, transfer.amount, transfer.currency)}
                </td>
              </tr>
            ))}
          </tbody>
        </DataTable>
      )}
    </Card>
  )
}

function Positions() {
  const { t, i18n } = useTranslation()
  const positions = useSimulatorPositions()
  const items = positions.data?.items ?? []
  return (
    <Card>
      <CardHeader title={t('simulator.positions.title')} description={t('simulator.positions.hint')} />
      <CardBody>
        {items.length === 0 ? (
          <p className="text-sm text-neutral-600">{t('simulator.positions.none')}</p>
        ) : (
          <ul className="divide-y divide-neutral-100 text-sm">
            {items.map((position) => (
              <li
                key={`${position.participantId}/${position.currency}`}
                className="flex items-center justify-between gap-3 py-2"
              >
                <span className="min-w-0">
                  <span className="block truncate">{systemText(t, position.participantName)}</span>
                  <span className="font-mono text-xs text-neutral-500">{position.participantId}</span>
                </span>
                <span className="text-right tabular-nums">
                  <span className="block font-medium">{money(t, i18n.language, position.net, position.currency)}</span>
                  <span className="text-xs text-neutral-500">
                    {t('simulator.positions.totals', {
                      received: money(t, i18n.language, position.received, position.currency),
                      sent: money(t, i18n.language, position.sent, position.currency),
                    })}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </CardBody>
    </Card>
  )
}

function Returns() {
  const { t, i18n } = useTranslation()
  const returns = useSimulatorReturns()
  const items = returns.data?.items ?? []
  return (
    <Card>
      <CardHeader title={t('simulator.returns.title')} description={t('simulator.returns.hint')} />
      <CardBody>
        {items.length === 0 ? (
          <p className="text-sm text-neutral-600">{t('simulator.returns.none')}</p>
        ) : (
          <ul className="divide-y divide-neutral-100 text-sm">
            {items.map((item) => (
              <li key={item.id} className="flex items-center justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="block">
                    <DateTime value={item.receivedAt} />
                  </span>
                  <span className="text-xs text-neutral-500">
                    {t(`simulator.returnStatuses.${item.status}`)}
                    {item.rejectionReason !== null && ` · ${t(`paymentReasons.${item.rejectionReason}`)}`}
                  </span>
                </span>
                <span className="tabular-nums">
                  {money(t, i18n.language, item.amount, item.currency === '' ? 'COP' : item.currency)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </CardBody>
    </Card>
  )
}

function Directory() {
  const { t } = useTranslation()
  const directory = useSimulatorDirectory()
  const participants = useSimulatorParticipants()
  const keys = (directory.data?.items ?? []).filter((key) => key.status === 'active')
  return (
    <Card>
      <CardHeader title={t('simulator.directory.title')} description={t('simulator.directory.hint')} />
      <CardBody className="flex flex-col gap-4">
        <div className="flex flex-wrap gap-2">
          {(participants.data?.items ?? []).map((participant) => (
            <Badge key={participant.id}>
              {t('simulator.directory.participant', { name: systemText(t, participant.name), id: participant.id })}
            </Badge>
          ))}
        </div>
        {keys.length === 0 ? (
          <p className="text-sm text-neutral-600">{t('simulator.directory.none')}</p>
        ) : (
          <ul className="divide-y divide-neutral-100 text-sm">
            {keys.map((key) => (
              <li key={key.id} className="flex flex-wrap items-center justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="block font-medium">{key.maskedName}</span>
                  <span className="font-mono text-xs break-all text-neutral-600">{`${keyTypeName(t, key.type)} · ${key.value}`}</span>
                </span>
                <span className="text-xs text-neutral-500">
                  {t('simulator.directory.participant', {
                    name: systemText(t, key.participantName),
                    id: key.participantId,
                  })}
                </span>
              </li>
            ))}
          </ul>
        )}
      </CardBody>
    </Card>
  )
}
