import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState } from '@/components/ui/states'
import { CalendarCheck, Download, FileSpreadsheet } from 'lucide-react'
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
import { formatMoney } from '@/lib/money'
import {
  queryKeys,
  useSimulatorMailboxFaults,
  useSimulatorParticipants,
  useSimulatorSettlement,
  useSimulatorSettlementPositions,
  useSimulatorStatementDifferences,
  useSimulatorStatementRequests,
  useSimulatorStatements,
} from '@/lib/queries'
import { railDay } from '@/lib/reconciliation'
import { simulator, simulatorFile } from '@/lib/simulator'
import { systemText } from '@/lib/system-texts'
import {
  FAULT_MODES,
  STATEMENT_DIFFERENCE_KINDS,
  type FaultMode,
  type SimMailboxFault,
  type SimSettlementClose,
  type SimStatement,
  type SimStatementRequest,
  type StatementDifferenceKind,
} from '@/lib/types'

/** COP's minor unit: the simulated rail settles pesos only. */
const MINOR_UNITS = 2

/**
 * The simulated rail's settlement day: its date and closing it (every participant gets the file of the date in its
 * mailbox), the active organization's files with their content, its position at the rail and in its last file, the
 * differences asked for its next file and those put in its files, and the mailbox's fault. Everything here is synthetic.
 */
export function SimulatorSettlementSection() {
  const { t } = useTranslation()
  const { active } = useActiveOrganization()
  const participants = useSimulatorParticipants()
  const participant =
    active === undefined ? undefined : (participants.data?.items ?? []).find((item) => item.reference === active.id)
  return (
    <section className="flex flex-col gap-6" aria-labelledby="settlementDay">
      <div>
        <h2 id="settlementDay" className="flex items-center gap-2 text-lg font-semibold text-neutral-900">
          <FileSpreadsheet className="size-5" aria-hidden />
          {t('simulator.settlement.title')}
        </h2>
        <p className="mt-1 text-sm text-neutral-600">{t('simulator.settlement.description')}</p>
      </div>
      <div className="grid gap-6 lg:grid-cols-2">
        <SettlementDayCard />
        <MailboxFault />
      </div>
      {participant === undefined ? (
        <Alert>
          {active === undefined ? t('simulator.bank.noOrganization') : t('simulator.settlement.notParticipant')}
        </Alert>
      ) : (
        <>
          <div className="grid gap-6 lg:grid-cols-2">
            <Position participantId={participant.id} />
            <DifferencesRequest participantId={participant.id} />
          </div>
          <Statements participantId={participant.id} />
          <PutDifferences participantId={participant.id} />
        </>
      )}
    </section>
  )
}

function money(t: ReturnType<typeof useTranslation>['t'], language: string, amount: number) {
  return formatMoney(t, language, amount, 'COP', MINOR_UNITS)
}

/** The settlement date and closing the day: one file per participant, published in its mailbox, and the date moves on. */
function SettlementDayCard() {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const settlement = useSimulatorSettlement()
  const [closed, setClosed] = useState<SimSettlementClose | null>(null)
  const close = useMutation({
    mutationFn: () => simulator<SimSettlementClose>('/settlement/day-closes', { method: 'POST' }),
    onSuccess: (answer) => setClosed(answer),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.simulator }),
  })
  const last = closed ?? settlement.data?.lastClose ?? null
  return (
    <Card>
      <CardHeader title={t('simulator.settlement.day.title')} description={t('simulator.settlement.day.hint')} />
      <CardBody className="flex flex-wrap items-end justify-between gap-6">
        <div className="flex flex-col gap-3">
          {settlement.isError && <ErrorState of={settlement} />}
          {settlement.data !== undefined && (
            <div>
              <div className="text-xs text-neutral-500">{t('simulator.settlement.day.date')}</div>
              <div className="text-xl font-semibold">
                {formatDate(railDay(settlement.data.settlementDate), i18n.language)}
              </div>
            </div>
          )}
          {last !== null && (
            <p className="text-sm text-neutral-600">
              {t('simulator.settlement.day.lastClose', {
                date: formatDate(railDay(last.settlementDate), i18n.language),
                files: t('counts.files', { count: last.files }),
                lines: t('counts.lines', { count: last.lines }),
                differences: t('counts.differencesOnPurpose', { count: last.differences }),
              })}
            </p>
          )}
        </div>
        <Button
          disabled={close.isPending}
          onClick={handler(async () => {
            if (await confirm(t('simulator.settlement.day.confirm'))) {
              close.mutate()
            }
          })}
        >
          <CalendarCheck className="size-4" aria-hidden />
          {close.isPending ? t('simulator.settlement.day.closing') : t('simulator.settlement.day.close')}
        </Button>
        {close.isError && <ErrorState of={close} />}
      </CardBody>
    </Card>
  )
}

/** The mailbox's fault: a repeated file, published twice as two entries of the mailbox. */
function MailboxFault() {
  const { t } = useTranslation()
  const faults = useSimulatorMailboxFaults()
  return (
    <Card>
      <CardHeader title={t('simulator.settlement.fault.title')} description={t('simulator.settlement.fault.hint')} />
      <CardBody className="flex flex-col gap-3">
        {faults.isError && <ErrorState of={faults} />}
        {(faults.data?.items ?? []).map((fault) => (
          <MailboxFaultRow key={`${fault.kind}/${fault.updatedAt}`} fault={fault} />
        ))}
      </CardBody>
    </Card>
  )
}

function MailboxFaultRow({ fault }: { fault: SimMailboxFault }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [mode, setMode] = useState<FaultMode>(fault.mode)
  const save = useMutation({
    mutationFn: () => simulator<SimMailboxFault>(`/settlement/faults/${fault.kind}`, { method: 'PUT', body: { mode } }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: [...queryKeys.simulator, 'settlement', 'faults'] }),
  })
  return (
    <div className="flex flex-wrap items-end gap-3">
      <div className="min-w-48 flex-1">
        <div className="text-sm font-medium text-neutral-900">{t(`simulator.settlement.fault.${fault.kind}.name`)}</div>
        <div className="text-xs text-neutral-500">{t(`simulator.settlement.fault.${fault.kind}.description`)}</div>
      </div>
      <div className="w-40">
        <Field label={t('simulator.faults.mode')} htmlFor={`mailbox-fault-${fault.kind}`}>
          <Select
            id={`mailbox-fault-${fault.kind}`}
            value={mode}
            onChange={(event) => setMode(event.target.value as FaultMode)}
          >
            {FAULT_MODES.map((option) => (
              <option key={option} value={option}>
                {t(`simulator.settlement.fault.modes.${option}`)}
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

/** The organization's position as the rail keeps it and as its last file closed. */
function Position({ participantId }: { participantId: string }) {
  const { t, i18n } = useTranslation()
  const positions = useSimulatorSettlementPositions(participantId)
  const position = positions.data?.items[0]
  return (
    <Card>
      <CardHeader
        title={t('simulator.settlement.position.title')}
        description={t('simulator.settlement.position.hint')}
      />
      <CardBody>
        {positions.isError && <ErrorState of={positions} />}
        {position !== undefined && (
          <DetailList
            items={[
              {
                label: t('simulator.settlement.position.participant'),
                value: t('simulator.directory.participant', {
                  name: systemText(t, position.participantName),
                  id: position.participantId,
                }),
              },
              {
                label: t('simulator.settlement.position.rail'),
                value: (
                  <span className="font-semibold tabular-nums">{money(t, i18n.language, position.railPosition)}</span>
                ),
              },
              {
                label: t('simulator.settlement.position.lastFile'),
                value:
                  position.lastFileClosing === null || position.lastFileDate === null
                    ? t('simulator.settlement.position.noFile')
                    : t('simulator.settlement.position.lastFileValue', {
                        amount: money(t, i18n.language, position.lastFileClosing),
                        number: position.lastFileSequence,
                        date: formatDate(railDay(position.lastFileDate), i18n.language),
                      }),
              },
            ]}
          />
        )}
      </CardBody>
    </Card>
  )
}

/** Asks for the organization's next file so many lines of each kind of difference; the close that builds it takes them. */
function DifferencesRequest({ participantId }: { participantId: string }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const requests = useSimulatorStatementRequests()
  const current = (requests.data?.items ?? []).find((item) => item.participantId === participantId)
  const [counts, setCounts] = useState<Record<StatementDifferenceKind, string>>({
    omitted: '',
    phantom: '',
    altered: '',
    duplicate: '',
    late: '',
  })
  const [saved, setSaved] = useState(false)
  const parsed = Object.fromEntries(
    STATEMENT_DIFFERENCE_KINDS.map((kind) => [
      kind,
      counts[kind].trim() === '' ? 0 : Number.parseInt(counts[kind], 10),
    ]),
  ) as Record<StatementDifferenceKind, number>
  const valid = STATEMENT_DIFFERENCE_KINDS.every(
    (kind) => Number.isInteger(parsed[kind]) && parsed[kind] >= 0 && parsed[kind] <= 50,
  )
  const save = useMutation({
    mutationFn: (body: Record<StatementDifferenceKind, number>) =>
      simulator<SimStatementRequest>(`/settlement/requests/${encodeURIComponent(participantId)}`, {
        method: 'PUT',
        body,
      }),
    onSuccess: () => {
      setSaved(true)
      setCounts({ omitted: '', phantom: '', altered: '', duplicate: '', late: '' })
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: [...queryKeys.simulator, 'settlement'] }),
  })
  return (
    <Card>
      <CardHeader
        title={t('simulator.settlement.request.title')}
        description={t('simulator.settlement.request.hint')}
      />
      <CardBody className="flex flex-col gap-4">
        <p className="text-sm text-neutral-700">
          {current === undefined
            ? t('simulator.settlement.request.none')
            : t('simulator.settlement.request.current', {
                list: STATEMENT_DIFFERENCE_KINDS.filter((kind) => current[kind] > 0)
                  .map((kind) => `${current[kind]} × ${t(`simulator.settlement.kinds.${kind}.name`)}`)
                  .join(', '),
              })}
        </p>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-5">
          {STATEMENT_DIFFERENCE_KINDS.map((kind) => (
            <Field key={kind} label={t(`simulator.settlement.kinds.${kind}.name`)} htmlFor={`request-${kind}`}>
              <Input
                id={`request-${kind}`}
                inputMode="numeric"
                autoComplete="off"
                placeholder="0"
                value={counts[kind]}
                onChange={(event) => {
                  setSaved(false)
                  setCounts((previous) => ({ ...previous, [kind]: event.target.value }))
                }}
              />
            </Field>
          ))}
        </div>
        <div className="flex flex-wrap gap-3">
          <Button disabled={!valid || save.isPending} onClick={() => save.mutate(parsed)}>
            {t('simulator.settlement.request.save')}
          </Button>
          <Button
            variant="ghost"
            disabled={save.isPending || current === undefined}
            onClick={() => save.mutate({ omitted: 0, phantom: 0, altered: 0, duplicate: 0, late: 0 })}
          >
            {t('simulator.settlement.request.clear')}
          </Button>
        </div>
        <p className="text-xs text-neutral-500">{t('simulator.settlement.request.rule')}</p>
        {save.isError && <ErrorState of={save} />}
        {saved && <Alert tone="success">{t('simulator.settlement.request.saved')}</Alert>}
      </CardBody>
    </Card>
  )
}

/** The organization's settlement files, newest first, with their numbers, balances and fingerprints. */
function Statements({ participantId }: { participantId: string }) {
  const { t, i18n } = useTranslation()
  const files = useSimulatorStatements(participantId)
  const items = files.data?.items ?? []
  const download = useMutation({
    mutationFn: (file: SimStatement) =>
      simulatorFile(
        `/settlement/files/${encodeURIComponent(file.id)}/content`,
        `camt.053-${file.participantId}-${file.settlementDate}.xml`,
      ),
  })
  return (
    <Card>
      <CardHeader title={t('simulator.settlement.files.title')} description={t('simulator.settlement.files.hint')} />
      {files.isError && (
        <CardBody>
          <ErrorState of={files} />
        </CardBody>
      )}
      {items.length === 0 ? (
        <CardBody>
          <p className="text-sm text-neutral-600">{t('simulator.settlement.files.none')}</p>
        </CardBody>
      ) : (
        <DataTable label={t('simulator.settlement.files.title')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('simulator.settlement.files.number')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.settlement.files.date')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('simulator.settlement.files.lines')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('simulator.settlement.files.closing')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.settlement.files.sha256')}
              </th>
              <th scope="col" className="py-2 pr-6 font-medium">
                {t('simulator.settlement.files.file')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((file) => (
              <tr key={file.id}>
                <td className="py-2.5 pr-4 pl-6 tabular-nums">{file.sequence}</td>
                <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-700">
                  {formatDate(railDay(file.settlementDate), i18n.language)}
                </td>
                <td className="py-2.5 pr-4 text-right tabular-nums">{file.creditCount + file.debitCount}</td>
                <td className="py-2.5 pr-4 text-right tabular-nums">{money(t, i18n.language, file.closingBalance)}</td>
                <td className="py-2.5 pr-4">
                  <span className="font-mono text-xs text-neutral-600" title={file.sha256}>
                    {file.sha256.slice(0, 16)}…
                  </span>
                </td>
                <td className="py-2.5 pr-6">
                  <Button variant="ghost" size="sm" disabled={download.isPending} onClick={() => download.mutate(file)}>
                    <Download className="size-4" aria-hidden />
                    {t('simulator.settlement.files.download')}
                  </Button>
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

/** The differences the simulator put in the organization's files, or could not put for lack of a line. */
function PutDifferences({ participantId }: { participantId: string }) {
  const { t, i18n } = useTranslation()
  const differences = useSimulatorStatementDifferences(participantId)
  const files = useSimulatorStatements(participantId)
  const numberOf = new Map((files.data?.items ?? []).map((file) => [file.id, file.sequence] as const))
  const items = differences.data?.items ?? []
  return (
    <Card>
      <CardHeader title={t('simulator.settlement.put.title')} description={t('simulator.settlement.put.hint')} />
      {differences.isError && (
        <CardBody>
          <ErrorState of={differences} />
        </CardBody>
      )}
      {items.length === 0 ? (
        <CardBody>
          <p className="text-sm text-neutral-600">{t('simulator.settlement.put.none')}</p>
        </CardBody>
      ) : (
        <DataTable label={t('simulator.settlement.put.title')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('simulator.settlement.put.file')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.settlement.put.kind')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('simulator.settlement.put.reference')}
              </th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">
                {t('simulator.settlement.put.settled')}
              </th>
              <th scope="col" className="py-2 pr-6 text-right font-medium">
                {t('simulator.settlement.put.inFile')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((difference) => (
              <tr key={difference.id}>
                <td className="py-2.5 pr-4 pl-6 tabular-nums">{numberOf.get(difference.statementId) ?? ''}</td>
                <td className="py-2.5 pr-4">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <Badge>{t(`simulator.settlement.kinds.${difference.kind}.name`)}</Badge>
                    {!difference.applied && (
                      <span className="text-xs text-amber-700">{t('simulator.settlement.put.notApplied')}</span>
                    )}
                  </div>
                </td>
                <td
                  className="max-w-56 truncate py-2.5 pr-4 font-mono text-xs text-neutral-600"
                  title={difference.reference ?? ''}
                >
                  {difference.reference ?? ''}
                </td>
                <td className="py-2.5 pr-4 text-right tabular-nums">
                  {difference.settledAmount === null ? '' : money(t, i18n.language, difference.settledAmount)}
                </td>
                <td className="py-2.5 pr-6 text-right tabular-nums">
                  {difference.fileAmount === null
                    ? t('simulator.settlement.put.absent')
                    : money(t, i18n.language, difference.fileAmount)}
                </td>
              </tr>
            ))}
          </tbody>
        </DataTable>
      )}
    </Card>
  )
}
