import { ArrowLeft } from 'lucide-react'
import { Identifier } from '@/components/identifier'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { BatchFileButton } from '@/components/batch-file-button'
import { DetailList } from '@/components/detail-list'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { BatchStatusBadge, PayoutStatusBadge } from '@/components/payout-status-badge'
import { Alert } from '@/components/ui/alert'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { actorName } from '@/lib/actors'
import { formatDateTime } from '@/lib/format'
import { bankFileKind, destinationText } from '@/lib/payouts'
import { useMembers, usePayoutBatch } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import type { Organization } from '@/lib/types'

/**
 * One batch: its number, how it was cut, its count and control sum, its file (name, type, message, fingerprint) and its
 * sending to the bank; its payouts in the order of the file; and the bank's files that answered them.
 */
export function PayoutBatchPage() {
  const { batchId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <BatchDetail key={`${active.id}/${batchId}`} organization={active} batchId={batchId} />
}

function BatchDetail({ organization, batchId }: { organization: Organization; batchId: string }) {
  const { t, i18n } = useTranslation()
  const detail = usePayoutBatch(organization.id, batchId)
  const members = useMembers(organization.id)

  const back = (
    <Link to="/payouts/batches" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('batch.back')}
    </Link>
  )

  if (detail.isPending) {
    return <LoadingState />
  }
  if (detail.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={detail} />
      </div>
    )
  }

  const { batch, payouts, bankFiles } = detail.data
  const when = (iso: string | null) => (iso === null ? '' : formatDateTime(iso, i18n.language))

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={t('batch.title', { number: batch.number })}
          description={t('batch.subtitle', {
            date: when(batch.closedAt),
            cutoff: t(`batches.cutoffs.${batch.cutoff}`),
          })}
        />
        <div className="flex flex-wrap items-center gap-3">
          <BatchStatusBadge status={batch.status} />
          <BatchFileButton organization={organization} batch={batch} />
        </div>
      </div>
      <div className="mt-4">
        <Alert>{t(`batchStatusNotes.${batch.status}`)}</Alert>
      </div>
      {batch.lastError !== null && batch.status === 'closed' && (
        <div className="mt-4">
          <Alert tone="error">
            {t('batch.lastError', { attempts: batch.sendAttempts, error: systemText(t, batch.lastError) })}
          </Alert>
        </div>
      )}
      <div className="mt-8 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('batch.details')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('batch.payouts'), value: String(batch.payoutCount) },
                {
                  label: t('batch.controlSum'),
                  value: (
                    <Money
                      organizationId={organization.id}
                      amount={batch.controlSum}
                      currency={batch.currency}
                      className="font-semibold"
                    />
                  ),
                },
                { label: t('batch.closedBy'), value: actorName(t, members.data?.items, batch.closedBy) },
                { label: t('batch.sentAt'), value: batch.sentAt === null ? t('batch.notSent') : when(batch.sentAt) },
                ...(batch.answeredAt === null ? [] : [{ label: t('batch.answeredAt'), value: when(batch.answeredAt) }]),
                { label: t('batch.statusQueries'), value: String(batch.statusQueries) },
              ]}
            />
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('batch.file')} description={t('batch.fileHint')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('batch.fileName'), value: <Identifier value={batch.file.name} /> },
                { label: t('batch.fileType'), value: batch.file.type },
                { label: t('batch.messageId'), value: <Identifier value={batch.file.messageId} /> },
                { label: t('batch.sha256'), value: <Identifier value={batch.file.sha256} /> },
                { label: t('batch.size'), value: t('batch.bytes', { count: batch.file.size }) },
                ...(batch.bankFileId === null
                  ? []
                  : [{ label: t('batch.bankFileId'), value: <Identifier value={batch.bankFileId} /> }]),
              ]}
            />
          </CardBody>
        </Card>
      </div>
      <Card className="mt-6">
        <CardHeader title={t('batch.payoutsTitle')} />
        <DataTable label={t('batch.payoutsTitle')}>
          <thead className="border-b border-neutral-200 text-xs text-neutral-500">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('batch.columns.position')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('batch.columns.wallet')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('batch.columns.destination')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('batch.columns.status')}
              </th>
              <th scope="col" className="py-2 pr-6 text-right font-medium">
                {t('batch.columns.amount')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100">
            {payouts.map((payout) => (
              <tr key={payout.id}>
                <td className="py-2.5 pr-4 pl-6 tabular-nums">
                  <Link to={`/payouts/${payout.id}`} className="font-medium text-accent-700 hover:underline">
                    {payout.batchPosition}
                  </Link>
                </td>
                <td className="py-2.5 pr-4">{payout.wallet.holderName ?? payout.wallet.id}</td>
                <td className="py-2.5 pr-4 text-neutral-700">
                  {payout.destination === null ? '' : destinationText(t, payout.destination)}
                </td>
                <td className="py-2.5 pr-4">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <PayoutStatusBadge status={payout.status} />
                    {payout.reason !== null && (
                      <span className="text-xs text-neutral-500">{t(`bankReasons.${payout.reason}`)}</span>
                    )}
                  </div>
                </td>
                <td className="py-2.5 pr-6 text-right">
                  <Money organizationId={organization.id} amount={payout.amount} currency={payout.currency} />
                </td>
              </tr>
            ))}
          </tbody>
        </DataTable>
      </Card>
      <Card className="mt-6">
        <CardHeader title={t('batch.bankFiles')} description={t('batch.bankFilesHint')} />
        <CardBody>
          {bankFiles.length === 0 ? (
            <p className="text-sm text-neutral-600">{t('batch.noBankFiles')}</p>
          ) : (
            <ul className="divide-y divide-neutral-100 text-sm">
              {bankFiles.map((file) => (
                <li key={file.id} className="flex flex-wrap items-center justify-between gap-3 py-2">
                  <span className="min-w-0">
                    <span className="block">
                      {t(`bankFileTypes.${bankFileKind(file.type)}`)} · <code>{file.type}</code>
                    </span>
                    <span className="font-mono text-xs break-all text-neutral-500">{file.messageId}</span>
                  </span>
                  <span className="text-right text-xs text-neutral-600">
                    <span className="block">{t(`bankFileStatuses.${file.status}`)}</span>
                    <span>{when(file.receivedAt)}</span>
                  </span>
                </li>
              ))}
            </ul>
          )}
        </CardBody>
      </Card>
    </div>
  )
}
