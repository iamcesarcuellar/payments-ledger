import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/cn'
import type { WebhookDeliveryStatus, WebhookStatus } from '@/lib/types'

const webhookTones: Record<WebhookStatus, string> = {
  active: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  paused: 'border-amber-200 bg-amber-50 text-amber-800',
  disabled: 'text-neutral-500',
}

const deliveryTones: Record<WebhookDeliveryStatus, string> = {
  pending: 'border-accent-600/30 bg-accent-50 text-accent-700',
  delivered: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  failed: 'border-red-200 bg-red-50 text-red-800',
}

/** Statuses of webhooks and of their deliveries come from the API as codes and are always shown through their translation. */
export function WebhookStatusBadge({ status }: { status: WebhookStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(webhookTones[status])}>{t(`webhookStatuses.${status}`)}</Badge>
}

export function WebhookDeliveryStatusBadge({ status }: { status: WebhookDeliveryStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(deliveryTones[status])}>{t(`webhookDeliveryStatuses.${status}`)}</Badge>
}
