import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { BatchFileButton } from '@/components/batch-file-button'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { CloseBatchNow, PayoutTabs } from '@/components/payout-section'
import { BatchStatusBadge } from '@/components/payout-status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { formatDateTime } from '@/lib/format'
import { problemMessage } from '@/lib/problems'
import { usePayoutBatches } from '@/lib/queries'
import { BATCH_STATUSES, type BatchStatus, type Organization } from '@/lib/types'

/**
 * The organization's payout batches, newest first: each with its number, its totals, its file's fingerprint and its
 * status, and the file to download, the same bytes every time.
 */
export function PayoutBatchesPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Batches key={active.id} organization={active} />
}

function Batches({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const [status, setStatus] = useState<BatchStatus | ''>('')
  const batches = usePayoutBatches(organization.id, status)
  const items = batches.data?.pages.flatMap((page) => page.items) ?? []

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('batches.title')} description={t('batches.description')} />
        <CloseBatchNow organization={organization} />
      </div>
      <div className="mt-6">
        <PayoutTabs />
      </div>
      <div className="mt-6 flex flex-col gap-6">
        <div className="w-44">
          <Field label={t('batches.filters.status')} htmlFor="batchStatus">
            <Select id="batchStatus" value={status} onChange={(event) => setStatus(event.target.value as BatchStatus | '')}>
              <option value="">{t('batches.filters.all')}</option>
              {BATCH_STATUSES.map((code) => (
                <option key={code} value={code}>
                  {t(`batchStatuses.${code}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        {batches.isPending && <p className="text-sm text-neutral-500">{t('app.loading')}</p>}
        {batches.isError && <Alert tone="error">{problemMessage(t, batches.error)}</Alert>}
        {batches.isSuccess && items.length === 0 && <Alert>{status === '' ? t('batches.emptyAll') : t('batches.empty')}</Alert>}
        {items.length > 0 && (
          <Card className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">{t('batches.columns.number')}</th>
                  <th scope="col" className="py-2 pr-4 font-medium">{t('batches.columns.closedAt')}</th>
                  <th scope="col" className="py-2 pr-4 font-medium">{t('batches.columns.status')}</th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">{t('batches.columns.payouts')}</th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">{t('batches.columns.total')}</th>
                  <th scope="col" className="py-2 pr-4 font-medium">{t('batches.columns.sha256')}</th>
                  <th scope="col" className="py-2 pr-6 font-medium">{t('batches.columns.file')}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((batch) => (
                  <tr key={batch.id}>
                    <td className="py-2.5 pr-4 pl-6">
                      <Link to={`/payouts/batches/${batch.id}`} className="font-medium text-accent-700 hover:underline">
                        {t('payouts.batchNumber', { number: batch.number })}
                      </Link>
                      <div className="text-xs text-neutral-500">{t(`batches.cutoffs.${batch.cutoff}`)}</div>
                    </td>
                    <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">{formatDateTime(batch.closedAt, i18n.language)}</td>
                    <td className="py-2.5 pr-4">
                      <BatchStatusBadge status={batch.status} />
                    </td>
                    <td className="py-2.5 pr-4 text-right tabular-nums">{batch.payoutCount}</td>
                    <td className="py-2.5 pr-4 text-right">
                      <Money organizationId={organization.id} amount={batch.controlSum} currency={batch.currency} />
                    </td>
                    <td className="py-2.5 pr-4">
                      <span className="font-mono text-xs text-neutral-600" title={batch.file.sha256}>
                        {batch.file.sha256.slice(0, 16)}…
                      </span>
                    </td>
                    <td className="py-2.5 pr-6">
                      <BatchFileButton organization={organization} batch={batch} size="sm" />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        )}
        {items.length > 0 && batches.hasNextPage && (
          <div>
            <Button variant="secondary" disabled={batches.isFetchingNextPage} onClick={() => void batches.fetchNextPage()}>
              {batches.isFetchingNextPage ? t('batches.loadingMore') : t('batches.loadMore')}
            </Button>
          </div>
        )}
      </div>
    </div>
  )
}
