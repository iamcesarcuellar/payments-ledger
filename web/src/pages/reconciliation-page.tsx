import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Inbox } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { ReconciliationProof } from '@/components/reconciliation-proof'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { formatDate, formatDateTime } from '@/lib/format'
import { problemMessage } from '@/lib/problems'
import { queryKeys, useDifferences, useSettlementFiles, type DifferenceFilters } from '@/lib/queries'
import { differenceState, differenceTone, fileName, fileTone, railDay } from '@/lib/reconciliation'
import {
  DIFFERENCE_TYPES,
  SETTLEMENT_FILE_STATUSES,
  type DifferenceStatus,
  type DifferenceType,
  type MailboxRead,
  type Organization,
  type SettlementFileStatus,
} from '@/lib/types'

/**
 * Reconciliation of the rail clearing account against the rail's settlement files: the proof of balance on top, the
 * files with their status, and the differences with their filters, which the address keeps.
 */
export function ReconciliationPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Reconciliation key={active.id} organization={active} />
}

function Reconciliation({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('reconciliation.title')} description={t('reconciliation.description')} />
        <ReadMailboxNow organization={organization} />
      </div>
      <div className="mt-8 flex flex-col gap-6">
        <ReconciliationProof organization={organization} />
        <Files organization={organization} />
        <Differences organization={organization} />
      </div>
    </div>
  )
}

/** Reads the rail's mailbox at once, for those who may; the worker reconciles what it keeps within seconds. */
function ReadMailboxNow({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [read, setRead] = useState<MailboxRead | null>(null)
  const mutation = useMutation({
    mutationFn: () => api<MailboxRead>('/reconciliation/mailbox/read', { method: 'POST', organizationId: organization.id }),
    onSuccess: (answer) => setRead(answer),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.reconciliation(organization.id) }),
  })
  if (!organization.permissions.includes('reconciliation.resolve')) {
    return null
  }
  return (
    <div className="flex max-w-xs flex-col items-end gap-2">
      <Button variant="secondary" disabled={mutation.isPending} onClick={() => mutation.mutate()}>
        <Inbox className="size-4" aria-hidden />
        {mutation.isPending ? t('reconciliation.mailbox.reading') : t('reconciliation.mailbox.read')}
      </Button>
      {mutation.isError && <Alert tone="error">{problemMessage(t, mutation.error)}</Alert>}
      {read !== null && (
        <p className="text-right text-xs text-neutral-600">
          {read.entries === 0
            ? t('reconciliation.mailbox.nothing')
            : t('reconciliation.mailbox.done', { stored: read.stored, repeated: read.repeated, conflicts: read.conflicts })}
        </p>
      )}
    </div>
  )
}

function Files({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const [status, setStatus] = useState<SettlementFileStatus | ''>('')
  const files = useSettlementFiles(organization.id, status)
  const items = files.data?.pages.flatMap((page) => page.items) ?? []
  return (
    <Card className="overflow-x-auto">
      <CardHeader title={t('reconciliation.files.title')} description={t('reconciliation.files.hint')} />
      <CardBody className="flex flex-col gap-4">
        <div className="w-52">
          <Field label={t('reconciliation.files.status')} htmlFor="fileStatus">
            <Select id="fileStatus" value={status} onChange={(event) => setStatus(event.target.value as SettlementFileStatus | '')}>
              <option value="">{t('reconciliation.files.all')}</option>
              {SETTLEMENT_FILE_STATUSES.map((code) => (
                <option key={code} value={code}>
                  {t(`reconciliation.fileStatuses.${code}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        {files.isPending && <p className="text-sm text-neutral-500">{t('app.loading')}</p>}
        {files.isError && <Alert tone="error">{problemMessage(t, files.error)}</Alert>}
        {files.isSuccess && items.length === 0 && <Alert>{t('reconciliation.files.empty')}</Alert>}
      </CardBody>
      {items.length > 0 && (
        <table className="w-full text-left text-sm">
          <thead className="border-y border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">{t('reconciliation.files.columns.file')}</th>
              <th scope="col" className="py-2 pr-4 font-medium">{t('reconciliation.files.columns.date')}</th>
              <th scope="col" className="py-2 pr-4 font-medium">{t('reconciliation.files.columns.status')}</th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">{t('reconciliation.files.columns.lines')}</th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">{t('reconciliation.files.columns.closing')}</th>
              <th scope="col" className="py-2 pr-6 text-right font-medium">{t('reconciliation.files.columns.differences')}</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((file) => {
              const opened = Object.values(file.photo?.differencesOpened ?? {}).reduce((sum, count) => sum + (count ?? 0), 0)
              return (
                <tr key={file.id}>
                  <td className="py-2.5 pr-4 pl-6">
                    <Link to={`/reconciliation/files/${file.id}`} className="font-medium text-accent-700 hover:underline">
                      {fileName(t, file.sequence)}
                    </Link>
                    <div className="text-xs text-neutral-500">{formatDateTime(file.receivedAt, i18n.language)}</div>
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-700">
                    {file.settlementDate === null ? '' : formatDate(railDay(file.settlementDate), i18n.language)}
                  </td>
                  <td className="py-2.5 pr-4">
                    <Badge className={fileTone(file.status)}>{t(`reconciliation.fileStatuses.${file.status}`)}</Badge>
                  </td>
                  <td className="py-2.5 pr-4 text-right tabular-nums">{file.lineCount ?? ''}</td>
                  <td className="py-2.5 pr-4 text-right">
                    {file.closingBalance !== null && (
                      <Money organizationId={organization.id} amount={file.closingBalance} currency="COP" />
                    )}
                  </td>
                  <td className="py-2.5 pr-6 text-right tabular-nums">{file.photo === null ? '' : opened}</td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}
      {items.length > 0 && files.hasNextPage && (
        <CardBody>
          <Button variant="secondary" disabled={files.isFetchingNextPage} onClick={() => void files.fetchNextPage()}>
            {files.isFetchingNextPage ? t('reconciliation.loadingMore') : t('reconciliation.loadMore')}
          </Button>
        </CardBody>
      )}
    </Card>
  )
}

/** The differences, with filters by type, status and file kept in the address. */
export function Differences({ organization, fileId }: { organization: Organization; fileId?: string }) {
  const { t, i18n } = useTranslation()
  const [params, setParams] = useSearchParams()
  const filters: DifferenceFilters = {
    type: (params.get('type') ?? '') as DifferenceType | '',
    status: (params.get('status') ?? (fileId === undefined ? 'open' : '')) as DifferenceStatus | '',
    fileId: fileId ?? params.get('fileId') ?? '',
  }
  const set = (name: string, value: string) => {
    const next = new URLSearchParams(params)
    next.set(name, value)
    setParams(next, { replace: true })
  }
  const differences = useDifferences(organization.id, filters)
  const items = differences.data?.pages.flatMap((page) => page.items) ?? []
  return (
    <Card className="overflow-x-auto">
      <CardHeader title={t('reconciliation.differences.title')} description={t('reconciliation.differences.hint')} />
      <CardBody className="flex flex-wrap gap-4">
        <div className="w-52">
          <Field label={t('reconciliation.differences.type')} htmlFor="differenceType">
            <Select id="differenceType" value={filters.type} onChange={(event) => set('type', event.target.value)}>
              <option value="">{t('reconciliation.differences.allTypes')}</option>
              {DIFFERENCE_TYPES.map((code) => (
                <option key={code} value={code}>
                  {t(`reconciliation.differenceTypes.${code}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        <div className="w-44">
          <Field label={t('reconciliation.differences.status')} htmlFor="differenceStatus">
            <Select id="differenceStatus" value={filters.status} onChange={(event) => set('status', event.target.value)}>
              <option value="">{t('reconciliation.differences.allStatuses')}</option>
              <option value="open">{t('reconciliation.differenceStatuses.open')}</option>
              <option value="closed">{t('reconciliation.differenceStatuses.closed')}</option>
            </Select>
          </Field>
        </div>
        {fileId === undefined && filters.fileId !== '' && (
          <div className="flex items-end">
            <Button variant="ghost" size="sm" onClick={() => set('fileId', '')}>
              {t('reconciliation.differences.anyFile')}
            </Button>
          </div>
        )}
      </CardBody>
      {differences.isPending && (
        <CardBody>
          <p className="text-sm text-neutral-500">{t('app.loading')}</p>
        </CardBody>
      )}
      {differences.isError && (
        <CardBody>
          <Alert tone="error">{problemMessage(t, differences.error)}</Alert>
        </CardBody>
      )}
      {differences.isSuccess && items.length === 0 && (
        <CardBody>
          <Alert>{t('reconciliation.differences.empty')}</Alert>
        </CardBody>
      )}
      {items.length > 0 && (
        <table className="w-full text-left text-sm">
          <thead className="border-y border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">{t('reconciliation.differences.columns.type')}</th>
              <th scope="col" className="py-2 pr-4 text-right font-medium">{t('reconciliation.differences.columns.amount')}</th>
              <th scope="col" className="py-2 pr-4 font-medium">{t('reconciliation.differences.columns.reference')}</th>
              <th scope="col" className="py-2 pr-4 font-medium">{t('reconciliation.differences.columns.opened')}</th>
              <th scope="col" className="py-2 pr-6 font-medium">{t('reconciliation.differences.columns.state')}</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {items.map((difference) => (
              <tr key={difference.id}>
                <td className="py-2.5 pr-4 pl-6">
                  <Link to={`/reconciliation/differences/${difference.id}`} className="hover:underline">
                    <Badge className={differenceTone(difference.type)}>{t(`reconciliation.differenceTypes.${difference.type}`)}</Badge>
                  </Link>
                </td>
                <td className="py-2.5 pr-4 text-right">
                  <Money organizationId={organization.id} amount={difference.amount} currency={difference.currency} />
                </td>
                <td className="max-w-56 truncate py-2.5 pr-4 font-mono text-xs text-neutral-600" title={difference.reference ?? ''}>
                  {difference.reference ?? t('reconciliation.differences.noReference')}
                </td>
                <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">{formatDateTime(difference.openedAt, i18n.language)}</td>
                <td className="py-2.5 pr-6 text-neutral-700">{differenceState(t, difference)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {items.length > 0 && differences.hasNextPage && (
        <CardBody>
          <Button variant="secondary" disabled={differences.isFetchingNextPage} onClick={() => void differences.fetchNextPage()}>
            {differences.isFetchingNextPage ? t('reconciliation.loadingMore') : t('reconciliation.loadMore')}
          </Button>
        </CardBody>
      )}
    </Card>
  )
}
