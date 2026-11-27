import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/cn'
import type { KeyStatus, PaymentStatus, ReturnStatus } from '@/lib/types'

const paymentTones: Record<PaymentStatus, string> = {
  received: 'text-neutral-600',
  accepted: 'border-accent-600/30 bg-accent-50 text-accent-700',
  rejected: 'border-red-200 bg-red-50 text-red-800',
  completed: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  unapplied: 'border-amber-200 bg-amber-50 text-amber-800',
  failed: 'border-red-200 bg-red-50 text-red-800',
  returned: 'text-neutral-600',
}

const returnTones: Record<ReturnStatus, string> = {
  pending: 'border-accent-600/30 bg-accent-50 text-accent-700',
  completed: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  rejected: 'border-red-200 bg-red-50 text-red-800',
}

const keyTones: Record<KeyStatus, string> = {
  pending: 'border-accent-600/30 bg-accent-50 text-accent-700',
  active: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  cancelling: 'border-amber-200 bg-amber-50 text-amber-800',
  cancelled: 'text-neutral-500',
  refused: 'border-red-200 bg-red-50 text-red-800',
}

/** Statuses of payments come from the API as codes and are always shown through their translation. */
export function PaymentStatusBadge({ status }: { status: PaymentStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(paymentTones[status])}>{t(`paymentStatuses.${status}`)}</Badge>
}

export function ReturnStatusBadge({ status }: { status: ReturnStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(returnTones[status])}>{t(`returnStatuses.${status}`)}</Badge>
}

export function KeyStatusBadge({ status }: { status: KeyStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(keyTones[status])}>{t(`keyStatuses.${status}`)}</Badge>
}
