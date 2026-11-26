import { useTranslation } from 'react-i18next'
import { formatMoney, minorUnitsOf } from '@/lib/money'
import { useCurrencies } from '@/lib/queries'
import { cn } from '@/lib/cn'

/** An amount of minor units, shown with its currency's decimals and code, in tabular figures. */
export function Money({
  organizationId,
  amount,
  currency,
  className,
}: {
  organizationId: string
  amount: number | bigint
  currency: string
  className?: string
}) {
  const { t, i18n } = useTranslation()
  const currencies = useCurrencies(organizationId)
  return (
    <span className={cn('whitespace-nowrap tabular-nums', className)}>
      {formatMoney(t, i18n.language, amount, currency, minorUnitsOf(currencies.data?.items, currency))}
    </span>
  )
}
