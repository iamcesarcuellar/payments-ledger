import { useMutation } from '@tanstack/react-query'
import { Identifier } from '@/components/identifier'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { downloadFile } from '@/lib/api'
import { formatDate, formatDateTime } from '@/lib/format'
import { useSettlementFile } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import { differenceState, differenceTone, fileName, fileTone, railDay } from '@/lib/reconciliation'
import { DIFFERENCE_TYPES, type Organization, type SettlementFile, type SettlementFileLine } from '@/lib/types'

/**
 * One settlement file: its figures as it states them, its status, the photo its reconciliation left, its lines with what
 * became of each, the differences it brought and every entry of the mailbox that carried it; and its download, the same
 * bytes every time (it carries no personal data, so every member may download it).
 */
export function ReconciliationFilePage() {
  const { fileId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <FileDetail key={`${active.id}/${fileId}`} organization={active} fileId={fileId} />
}

function FileDetail({ organization, fileId }: { organization: Organization; fileId: string }) {
  const { t, i18n } = useTranslation()
  const detail = useSettlementFile(organization.id, fileId)
  const back = (
    <Link to="/reconciliation" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('reconciliation.file.back')}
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
  const { file, lines, differences, receipts } = detail.data
  const money = (amount: number | null, className?: string) =>
    amount === null ? (
      ''
    ) : (
      <Money organizationId={organization.id} amount={amount} currency="COP" className={className} />
    )
  const when = (iso: string | null) => (iso === null ? '' : formatDateTime(iso, i18n.language))
  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={fileName(t, file.sequence)}
          description={
            file.settlementDate === null
              ? undefined
              : t('reconciliation.file.subtitle', {
                  date: formatDate(railDay(file.settlementDate), i18n.language),
                })
          }
        />
        <div className="flex flex-wrap items-center gap-3">
          <Badge className={fileTone(file.status)}>{t(`reconciliation.fileStatuses.${file.status}`)}</Badge>
          <DownloadButton organization={organization} file={file} />
        </div>
      </div>
      <div className="mt-4">
        <Alert tone={file.status === 'rejected' ? 'error' : 'info'}>
          {file.status === 'rejected'
            ? t('reconciliation.file.rejected', { reason: systemText(t, file.rejectionReason) })
            : t(`reconciliation.fileStatusNotes.${file.status}`)}
        </Alert>
      </div>
      <div className="mt-8 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('reconciliation.file.figures')} description={t('reconciliation.file.figuresHint')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('reconciliation.file.periodFrom'), value: when(file.periodFrom) },
                { label: t('reconciliation.file.periodTo'), value: when(file.periodTo) },
                { label: t('reconciliation.file.opening'), value: money(file.openingBalance) },
                {
                  label: t('reconciliation.file.credits', { count: file.creditCount ?? 0 }),
                  value: money(file.creditSum),
                },
                {
                  label: t('reconciliation.file.debits', { count: file.debitCount ?? 0 }),
                  value: money(file.debitSum),
                },
                { label: t('reconciliation.file.closing'), value: money(file.closingBalance, 'font-semibold') },
                { label: t('reconciliation.file.messageId'), value: <Identifier value={file.messageId} /> },
                { label: t('reconciliation.file.sha256'), value: <Identifier value={file.sha256} /> },
                { label: t('reconciliation.file.size'), value: t('reconciliation.file.bytes', { count: file.size }) },
                { label: t('reconciliation.file.receivedAt'), value: when(file.receivedAt) },
              ]}
            />
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('reconciliation.file.photo')} description={t('reconciliation.file.photoHint')} />
          <CardBody>
            {file.photo === null ? (
              <p className="text-sm text-neutral-600">{t('reconciliation.file.noPhoto')}</p>
            ) : (
              <DetailList
                items={[
                  { label: t('reconciliation.file.reconciledAt'), value: when(file.reconciledAt) },
                  { label: t('reconciliation.proof.ledgerBalance'), value: money(file.photo.ledgerBalance) },
                  { label: t('reconciliation.proof.inTransit'), value: money(file.photo.inTransit) },
                  { label: t('reconciliation.file.openAmount'), value: money(file.photo.openAmount) },
                  { label: t('reconciliation.proof.unexplained'), value: money(file.photo.unexplained) },
                  { label: t('reconciliation.file.matchedLines'), value: String(file.photo.matchedLines) },
                  ...DIFFERENCE_TYPES.filter((type) => (file.photo?.differencesOpened[type] ?? 0) > 0).map((type) => ({
                    label: t(`reconciliation.differenceTypes.${type}`),
                    value: String(file.photo?.differencesOpened[type] ?? 0),
                  })),
                ]}
              />
            )}
          </CardBody>
        </Card>
      </div>
      <Card className="mt-6">
        <CardHeader title={t('reconciliation.file.lines')} description={t('reconciliation.file.linesHint')} />
        {lines.length === 0 ? (
          <CardBody>
            <p className="text-sm text-neutral-600">{t('reconciliation.file.noLines')}</p>
          </CardBody>
        ) : (
          <DataTable label={t('reconciliation.file.lines')}>
            <thead className="border-b border-neutral-200 text-xs text-neutral-500">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                  {t('reconciliation.file.columns.line')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('reconciliation.file.columns.kind')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('reconciliation.file.columns.reference')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('reconciliation.file.columns.settled')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('reconciliation.file.columns.amount')}
                </th>
                <th scope="col" className="py-2 pr-6 font-medium">
                  {t('reconciliation.file.columns.outcome')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {lines.map((line) => (
                <tr key={line.lineNo}>
                  <td className="py-2.5 pr-4 pl-6 tabular-nums">{line.lineNo}</td>
                  <td className="py-2.5 pr-4">
                    <div>{t(`reconciliation.lineKinds.${line.kind}`)}</div>
                    <div className="text-xs text-neutral-500">{t(`sides.${line.direction}`)}</div>
                  </td>
                  <td
                    className="max-w-56 truncate py-2.5 pr-4 font-mono text-xs text-neutral-600"
                    title={line.reference}
                  >
                    {line.reference}
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">
                    {formatDate(railDay(line.settlementDate), i18n.language)}
                  </td>
                  <td className="py-2.5 pr-4 text-right">
                    {money(line.direction === 'credit' ? line.amount : -line.amount)}
                  </td>
                  <td className="py-2.5 pr-6">
                    <LineOutcome line={line} reconciled={file.status === 'reconciled'} />
                  </td>
                </tr>
              ))}
            </tbody>
          </DataTable>
        )}
      </Card>
      <Card className="mt-6">
        <CardHeader title={t('reconciliation.file.differences')} />
        {differences.length === 0 ? (
          <CardBody>
            <p className="text-sm text-neutral-600">{t('reconciliation.file.noDifferences')}</p>
          </CardBody>
        ) : (
          <ul className="divide-y divide-neutral-100 text-sm">
            {differences.map((difference) => (
              <li key={difference.id} className="flex flex-wrap items-center justify-between gap-3 px-6 py-2.5">
                <Link
                  to={`/reconciliation/differences/${difference.id}`}
                  className="flex items-center gap-2 hover:underline"
                >
                  <Badge className={differenceTone(difference.type)}>
                    {t(`reconciliation.differenceTypes.${difference.type}`)}
                  </Badge>
                  <span className="font-mono text-xs text-neutral-600">
                    {difference.reference ?? t('reconciliation.differences.noReference')}
                  </span>
                </Link>
                <span className="flex items-center gap-3">
                  <Money organizationId={organization.id} amount={difference.amount} currency={difference.currency} />
                  <span className="text-xs text-neutral-600">{differenceState(t, difference)}</span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </Card>
      <Card className="mt-6">
        <CardHeader title={t('reconciliation.file.receipts')} description={t('reconciliation.file.receiptsHint')} />
        <CardBody>
          <ul className="divide-y divide-neutral-100 text-sm">
            {receipts.map((receipt) => (
              <li key={receipt.mailboxSequence} className="flex flex-wrap items-center justify-between gap-3 py-2">
                <span>{t('reconciliation.file.receipt', { sequence: receipt.mailboxSequence })}</span>
                <span className="text-right text-xs text-neutral-600">
                  <span className="block">{t(`reconciliation.receiptOutcomes.${receipt.outcome}`)}</span>
                  <span>{when(receipt.receivedAt)}</span>
                </span>
              </li>
            ))}
          </ul>
        </CardBody>
      </Card>
    </div>
  )
}

/** What became of a line once its file was reconciled: matched, a duplicate, or part of an open difference. */
function LineOutcome({ line, reconciled }: { line: SettlementFileLine; reconciled: boolean }) {
  const { t } = useTranslation()
  if (!reconciled || line.role === null) {
    return <span className="text-xs text-neutral-500">{t('reconciliation.lineOutcomes.notYet')}</span>
  }
  if (line.openDifferenceId !== null) {
    return (
      <Link
        to={`/reconciliation/differences/${line.openDifferenceId}`}
        className="text-xs font-medium text-amber-800 hover:underline"
      >
        {t(
          line.role === 'duplicate'
            ? 'reconciliation.lineOutcomes.duplicate'
            : 'reconciliation.lineOutcomes.difference',
        )}
      </Link>
    )
  }
  return (
    <span className="text-xs text-emerald-800">
      {t(
        line.role === 'duplicate'
          ? 'reconciliation.lineOutcomes.duplicateResolved'
          : 'reconciliation.lineOutcomes.matched',
      )}
    </span>
  )
}

function DownloadButton({ organization, file }: { organization: Organization; file: SettlementFile }) {
  const { t } = useTranslation()
  const download = useMutation({
    mutationFn: () =>
      downloadFile(`/reconciliation/settlement-files/${encodeURIComponent(file.id)}/content`, {
        organizationId: organization.id,
        fallbackName: `settlement-file-${file.sequence ?? file.id}.xml`,
      }),
  })
  return (
    <div className="flex flex-col gap-1">
      <Button variant="secondary" disabled={download.isPending} onClick={() => download.mutate()}>
        <Download className="size-4" aria-hidden />
        {t('reconciliation.file.download')}
      </Button>
      {download.isError && <ErrorState of={download} />}
    </div>
  )
}
