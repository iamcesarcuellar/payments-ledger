import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/cn'
import type { HoldStatus } from '@/lib/types'

const tones: Record<HoldStatus, string> = {
  active: 'border-accent-600/30 bg-accent-50 text-accent-700',
  captured: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  released: 'text-neutral-600',
  expired: 'border-amber-200 bg-amber-50 text-amber-800',
}

/** Statuses of holds come from the API as codes and are always shown through their translation. */
export function HoldStatusBadge({ status }: { status: HoldStatus }) {
  const { t } = useTranslation()
  return <Badge className={cn(tones[status])}>{t(`holdStatuses.${status}`)}</Badge>
}
