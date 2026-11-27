import { useMutation } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { downloadFile } from '@/lib/api'
import { problemMessage } from '@/lib/problems'
import type { Organization, PayoutBatch } from '@/lib/types'

/**
 * Downloads a batch's file, the same bytes every time, under the name the API gives it. The file carries the holders'
 * documents and bank account numbers, so it is offered only to those who may close batches, as the API asks.
 */
export function BatchFileButton({ organization, batch, size = 'md' }: { organization: Organization; batch: PayoutBatch; size?: 'sm' | 'md' }) {
  if (!organization.permissions.includes('payout.batches.close')) {
    return null
  }
  return <DownloadButton organization={organization} batch={batch} size={size} />
}

function DownloadButton({ organization, batch, size }: { organization: Organization; batch: PayoutBatch; size: 'sm' | 'md' }) {
  const { t } = useTranslation()
  const download = useMutation({
    mutationFn: () =>
      downloadFile(`/payout-batches/${encodeURIComponent(batch.id)}/file`, {
        organizationId: organization.id,
        fallbackName: batch.file.name,
      }),
  })
  return (
    <div className="flex flex-col gap-1">
      <Button variant="secondary" size={size} disabled={download.isPending} onClick={() => download.mutate()}>
        <Download className="size-4" aria-hidden />
        {t('batches.download')}
      </Button>
      {download.isError && <Alert tone="error">{problemMessage(t, download.error)}</Alert>}
    </div>
  )
}
