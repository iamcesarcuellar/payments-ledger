import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/cn'
import type { AccountStatus } from '@/lib/types'

/** Statuses come from the API as codes and are always shown through their translation. */
export function StatusBadge({ status }: { status: AccountStatus }) {
  const { t } = useTranslation()
  return (
    <Badge
      className={cn(status === 'active' ? 'border-emerald-200 bg-emerald-50 text-emerald-800' : 'text-neutral-500')}
    >
      {t(`accountStatuses.${status}`)}
    </Badge>
  )
}
