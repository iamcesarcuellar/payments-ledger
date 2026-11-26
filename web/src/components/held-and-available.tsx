import { useTranslation } from 'react-i18next'
import { Money } from '@/components/money'

/** The small line under a balance: what holds set aside of it and what is available. */
export function HeldAndAvailable({
  organizationId,
  held,
  available,
  currency,
}: {
  organizationId: string
  held: number
  available: number
  currency: string
}) {
  const { t } = useTranslation()
  return (
    <div className="text-xs whitespace-nowrap text-neutral-500">
      {t('balances.held')} <Money organizationId={organizationId} amount={held} currency={currency} />
      <span aria-hidden> · </span>
      {t('balances.available')} <Money organizationId={organizationId} amount={available} currency={currency} />
    </div>
  )
}
