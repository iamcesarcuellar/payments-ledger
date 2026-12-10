import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState } from '@/components/ui/states'
import { CalendarCheck, Download, Landmark } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { formatDate } from '@/lib/format'
import { handler } from '@/lib/handler'
import { formatMoney, parseAmount, toJsonAmount } from '@/lib/money'
import { bankFileKind } from '@/lib/payouts'
import {
  queryKeys,
  useSimulatorBank,
  useSimulatorBankAccounts,
  useSimulatorBankFaults,
  useSimulatorBankFiles,
  useSimulatorParticipants,
} from '@/lib/queries'
import { simulator, simulatorFile } from '@/lib/simulator'
import { systemText } from '@/lib/system-texts'
import {
  BANK_FAULT_KINDS,
  FAULT_MODES,
  type FaultMode,
  type SimBankDeposit,
  type SimBankFault,
  type SimBankFile,
  type SimDayClose,
} from '@/lib/types'

/** COP's minor unit: the simulated bank keeps pesos only. */
const MINOR_UNITS = 2

/**
 * The simulated bank of the local stack: its business date and closing the day, the active organization's account with
 * its balance and a deposit, the files it received and published for that account, and its four faults. Everything here
 * is synthetic and local.
 */
export function SimulatorBankSection() {
  const { t } = useTranslation()
  const { active } = useActiveOrganization()
  const participants = useSimulatorParticipants()
  const participant =
    active === undefined ? undefined : (participants.data?.items ?? []).find((item) => item.reference === active.id)
  return (
    <section className="flex flex-col gap-6" aria-labelledby="simulatedBank">
      <div>
        <h2 id="simulatedBank" className="flex items-center gap-2 text-lg font-semibold text-neutral-900">
          <Landmark className="size-5" aria-hidden />
          {t('simulator.bank.title')}
        </h2>
        <p className="mt-1 text-sm text-neutral-600">{t('simulator.bank.description')}</p>
      </div>
      <BankDay />
      {participant === undefined ? (
        <Alert>{active === undefined ? t('simulator.bank.noOrganization') : t('simulator.bank.notParticipant')}</Alert>
      ) : (
        <div className="grid gap-6 lg:grid-cols-2">
          <BankAccount participantId={participant.id} participantName={systemText(t, participant.name)} />
          <BankFaults />
        </div>
      )}
      {participant !== undefined && <BankFiles participantId={participant.id} />}
    </section>
  )
}

/** The business date, and closing the day: it decides the day's batches and publishes their reports. */
function BankDay() {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const bank = useSimulatorBank()
  const [closed, setClosed] = useState<SimDayClose | null>(null)
  const close = useMutation({
    mutationFn: () => simulator<SimDayClose>('/bank/day-closes', { method: 'POST' }),
    onSuccess: (answer) => setClosed(answer),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.simulator }),
  })
  const last = closed ?? bank.data?.lastClose ?? null
  return (
    <Card>
      <CardHeader title={t('simulator.bank.day.title')} description={t('simulator.bank.day.hint')} />
      <CardBody className="flex flex-wrap items-end justify-between gap-6">
        <div className="flex flex-col gap-3">
          {bank.isError && <ErrorState of={bank} />}
          {bank.data !== undefined && (
            <div>
              <div className="text-xs text-neutral-500">{t('simulator.bank.day.businessDate')}</div>
              <div className="text-xl font-semibold">
                {formatDate(`${bank.data.businessDate}T12:00:00Z`, i18n.language)}
              </div>
            </div>
          )}
          {last !== null && (
            <p className="text-sm text-neutral-600">
              {t('simulator.bank.day.lastClose', {
                date: formatDate(`${last.businessDate}T12:00:00Z`, i18n.language),
                batches: t('counts.batches', { count: last.batches }),
                paid: t('counts.payoutsPaid', { count: last.paid }),
                rejected: t('counts.payoutsRejected', { count: last.rejected }),
                returned: t('counts.payoutsReturned', { count: last.returned }),
                published: t('counts.filesPublished', { count: last.published }),
              })}
            </p>
          )}
        </div>
        <Button
          disabled={close.isPending}
          onClick={handler(async () => {
            if (await confirm(t('simulator.bank.day.confirm'))) {
              close.mutate()
            }
          })}
        >
          <CalendarCheck className="size-4" aria-hidden />
          {close.isPending ? t('simulator.bank.day.closing') : t('simulator.bank.day.close')}
        </Button>
        {close.isError && <ErrorState of={close} />}
      </CardBody>
    </Card>
  )
}

/** The organization's account at the bank, with its balance, and a deposit with a reference used once. */
function BankAccount({ participantId, participantName }: { participantId: string; participantName: string }) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const accounts = useSimulatorBankAccounts()
  const account = (accounts.data?.items ?? []).find((item) => item.participantId === participantId)
  const [amountText, setAmountText] = useState('')
  const [reference, setReference] = useState('')
  const [done, setDone] = useState<SimBankDeposit | null>(null)
  const amount = parseAmount(amountText, MINOR_UNITS)
  const deposit = useMutation({
    mutationFn: () => {
      if (amount === null) {
        throw new Error('no amount')
      }
      return simulator<SimBankDeposit>('/bank/deposits', {
        method: 'POST',
        body: { participantId, amount: toJsonAmount(amount), reference: reference.trim() },
      })
    },
    onSuccess: (answer) => {
      setDone(answer)
      setAmountText('')
      setReference('')
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: [...queryKeys.simulator, 'bank'] }),
  })
  const money = (value: number) => formatMoney(t, i18n.language, value, 'COP', MINOR_UNITS)
  return (
    <Card>
      <CardHeader title={t('simulator.bank.account.title')} description={t('simulator.bank.account.hint')} />
      <CardBody className="flex flex-col gap-4">
        {account === undefined ? (
          <p className="text-sm text-neutral-600">{t('simulator.bank.account.none', { name: participantName })}</p>
        ) : (
          <DetailList
            items={[
              {
                label: t('simulator.bank.account.client'),
                value: t('simulator.directory.participant', { name: participantName, id: participantId }),
              },
              {
                label: t('simulator.bank.account.number'),
                value: <span className="font-mono text-xs">{account.accountNumber}</span>,
              },
              {
                label: t('simulator.bank.account.balance'),
                value: <span className="font-semibold tabular-nums">{money(account.balance)}</span>,
              },
            ]}
          />
        )}
        <form
          className="flex flex-wrap items-end gap-3 border-t border-neutral-100 pt-4"
          onSubmit={(event) => {
            event.preventDefault()
            if (amount !== null && reference.trim() !== '') {
              setDone(null)
              deposit.mutate()
            }
          }}
        >
          <div className="w-44">
            <Field
              label={t('simulator.bank.account.amount')}
              htmlFor="bankDepositAmount"
              hint={t('simulator.send.amountHint')}
            >
              <Input
                id="bankDepositAmount"
                inputMode="decimal"
                autoComplete="off"
                value={amountText}
                onChange={(event) => setAmountText(event.target.value)}
              />
            </Field>
          </div>
          <div className="min-w-48 flex-1">
            <Field
              label={t('simulator.bank.account.reference')}
              htmlFor="bankDepositReference"
              hint={t('simulator.bank.account.referenceHint')}
            >
              <Input
                id="bankDepositReference"
                maxLength={64}
                autoComplete="off"
                value={reference}
                onChange={(event) => setReference(event.target.value)}
              />
            </Field>
          </div>
          <Button type="submit" disabled={deposit.isPending || amount === null || reference.trim() === ''}>
            {deposit.isPending ? t('simulator.bank.account.depositing') : t('simulator.bank.account.deposit')}
          </Button>
        </form>
        {deposit.isError && <ErrorState of={deposit} />}
        {done !== null && (
          <Alert tone="success">
            {t('simulator.bank.account.deposited', { amount: money(done.amount), reference: done.reference })}
          </Alert>
        )}
      </CardBody>
    </Card>
  )
}

/** The bank's four faults, each off, for the next batch, or on until switched off. */
function BankFaults() {
  const { t } = useTranslation()
  const faults = useSimulatorBankFaults()
  const byKind = new Map((faults.data?.items ?? []).map((fault) => [fault.kind, fault] as const))
  return (
    <Card>
      <CardHeader title={t('simulator.bank.faults.title')} description={t('simulator.bank.faults.hint')} />
      <CardBody className="flex flex-col gap-3">
        {faults.isError && <ErrorState of={faults} />}
        {BANK_FAULT_KINDS.map((kind) => {
          const fault = byKind.get(kind)
          return fault === undefined ? null : <BankFaultRow key={`${fault.kind}/${fault.updatedAt}`} fault={fault} />
        })}
      </CardBody>
    </Card>
  )
}

function BankFaultRow({ fault }: { fault: SimBankFault }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [mode, setMode] = useState<FaultMode>(fault.mode)
  const save = useMutation({
    mutationFn: () => simulator<SimBankFault>(`/bank/faults/${fault.kind}`, { method: 'PUT', body: { mode } }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: [...queryKeys.simulator, 'bank', 'faults'] }),
  })
  return (
    <div className="flex flex-wrap items-end gap-3 border-b border-neutral-100 pb-3 last:border-b-0">
      <div className="min-w-48 flex-1">
        <div className="text-sm font-medium text-neutral-900">{t(`bankFaults.${fault.kind}.name`)}</div>
        <div className="text-xs text-neutral-500">{t(`bankFaults.${fault.kind}.description`)}</div>
      </div>
      <div className="w-40">
        <Field label={t('simulator.faults.mode')} htmlFor={`bank-fault-${fault.kind}`}>
          <Select
            id={`bank-fault-${fault.kind}`}
            value={mode}
            onChange={(event) => setMode(event.target.value as FaultMode)}
          >
            {FAULT_MODES.map((option) => (
              <option key={option} value={option}>
                {t(`simulator.bank.faults.modes.${option}`)}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      <Button variant="secondary" disabled={mode === fault.mode || save.isPending} onClick={() => save.mutate()}>
        {t('simulator.faults.save')}
      </Button>
      {save.isError && <ErrorState of={save} />}
    </div>
  )
}

/** The files of the organization's account: the batches it sent and the reports and notices the bank published for it. */
function BankFiles({ participantId }: { participantId: string }) {
  const { t } = useTranslation()
  const files = useSimulatorBankFiles(participantId)
  const items = files.data?.items ?? []
  const download = useMutation({
    mutationFn: (file: SimBankFile) =>
      simulatorFile(`/bank/files/${encodeURIComponent(file.id)}/content`, `${file.type}-${file.messageId}.xml`),
  })
  return (
    <Card>
      <CardHeader title={t('simulator.bank.files.title')} description={t('simulator.bank.files.hint')} />
      {files.isError && (
        <CardBody>
          <ErrorState of={files} />
        </CardBody>
      )}
      {items.length === 0 ? (
        <CardBody>
          <p className="text-sm text-neutral-600">{t('simulator.bank.files.none')}</p>
        </CardBody>
      ) : (
        <DataTable label={t('simulator.bank.files.title')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('simulator.bank.files.createdAt')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.bank.files.type')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.bank.files.message')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.bank.files.state')}
              </th>
              <th scope="col" className="py-2 pr-6 font-medium">
                {t('simulator.bank.files.file')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((file) => (
              <tr key={file.id}>
                <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">
                  <DateTime value={file.createdAt} />
                </td>
                <td className="py-2.5 pr-4">
                  <div>{t(`bankFileTypes.${bankFileKind(file.type)}`)}</div>
                  <code className="block text-xs text-neutral-500">{file.type}</code>
                </td>
                <td className="py-2.5 pr-4">
                  <div className="font-mono text-xs break-all">{file.messageId}</div>
                  <div className="font-mono text-xs text-neutral-500" title={file.sha256}>
                    {t('simulator.bank.files.sha256', { value: file.sha256.slice(0, 16) })}
                  </div>
                </td>
                <td className="py-2.5 pr-4">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <Badge>{t(`simulator.bank.files.states.${fileState(file)}`)}</Badge>
                    {file.faults.length > 0 && (
                      <span className="text-xs text-amber-700">
                        {file.faults.map((kind) => t(`bankFaults.${kind}.name`)).join(', ')}
                      </span>
                    )}
                  </div>
                </td>
                <td className="py-2.5 pr-6">
                  {file.direction === 'received' ? (
                    <span className="text-xs text-neutral-500">{t('simulator.bank.files.inTheLedger')}</span>
                  ) : (
                    <Button
                      variant="ghost"
                      size="sm"
                      disabled={download.isPending}
                      onClick={() => download.mutate(file)}
                    >
                      <Download className="size-4" aria-hidden />
                      {t('simulator.bank.files.download')}
                    </Button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </DataTable>
      )}
      {download.isError && (
        <CardBody>
          <ErrorState of={download} />
        </CardBody>
      )}
    </Card>
  )
}

/** Where a file stands: received from the client, published in its outbox, held for a later close, or held until asked. */
function fileState(file: SimBankFile): 'received' | 'published' | 'late' | 'withheld' {
  if (file.direction === 'received') return 'received'
  if (file.sequence !== null) return 'published'
  return file.withheld ? 'withheld' : 'late'
}
