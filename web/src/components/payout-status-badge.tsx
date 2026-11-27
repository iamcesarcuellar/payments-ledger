import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/cn'
import type { BatchStatus, PayoutStatus, RefundStatus } from '@/lib/types'

const payoutTones: Record<PayoutStatus, string> = {
  requested: 'border-accent-600/30 bg-accent-50 text-accent-700',
  cancelled: 'text-neutral-500',
  batched: 'border-accent-600/30 bg-accent-50 text-accent-700',
  sent: 'border-accent-600/30 bg-accent-50 text-accent-700',
  paid: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  rejected: 'border-red-200 bg-red-50 text-red-800',
  returned: 'border-amber-200 bg-amber-50 text-amber-800',
}

const batchTones: Record<BatchStatus, string> = {
  closed: 'border-accent-600/30 bg-accent-50 text-accent-700',
  sent: 'border-accent-600/30 bg-accent-50 text-accent-700',
  answered: 'border-emerald-200 bg-emerald-50 text-emerald-800',
}

const refundTones: Record<RefundStatus, string> = {
  pending: 'border-accent-600/30 bg-accent-50 text-accent-700',
  completed: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  rejected: 'border-red-200 bg-red-50 text-red-800',
}

/** Statuses of payouts, batches and refunds come from the API as codes and are always shown through their translation. */
export function PayoutStatusBadge({ status }: { status: PayoutStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(payoutTones[status])}>{t(`payoutStatuses.${status}`)}</Badge>
}

export function BatchStatusBadge({ status }: { status: BatchStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(batchTones[status])}>{t(`batchStatuses.${status}`)}</Badge>
}

export function RefundStatusBadge({ status }: { status: RefundStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(refundTones[status])}>{t(`refundStatuses.${status}`)}</Badge>
}
