import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/cn'
import type { EntryKind } from '@/lib/types'

/** Kinds of entry come from the API as codes and are always shown through their translation. */
export function EntryKindBadge({ kind }: { kind: EntryKind }) {
  const { t } = useTranslation()
  return (
    <Badge
      className={cn(
        kind === 'reversal' && 'border-amber-200 bg-amber-50 text-amber-800',
        kind === 'hold_capture' && 'border-accent-600/30 bg-accent-50 text-accent-700',
        kind === 'incoming_payment' && 'border-emerald-200 bg-emerald-50 text-emerald-800',
        kind === 'payment_return' && 'border-amber-200 bg-amber-50 text-amber-800',
        (kind === 'payout_request' || kind === 'payout_settlement') &&
          'border-accent-600/30 bg-accent-50 text-accent-700',
        (kind === 'payout_cancellation' || kind === 'payout_rejection' || kind === 'payout_return') &&
          'border-amber-200 bg-amber-50 text-amber-800',
        kind === 'reconciliation_adjustment' && 'border-violet-200 bg-violet-50 text-violet-800',
      )}
    >
      {t(`entryKinds.${kind}`)}
    </Badge>
  )
}
