import { useTranslation } from 'react-i18next'
import { formatDate, formatDateTime } from '@/lib/format'

/**
 * The one way the panel shows an instant: in the reader's language and time zone, marked up as a time so that its exact
 * value travels with it. {@code date} shows the day only.
 */
export function DateTime({ value, date = false, className }: { value: string; date?: boolean; className?: string }) {
  const { i18n } = useTranslation()
  return (
    <time dateTime={value} className={className}>
      {date ? formatDate(value, i18n.language) : formatDateTime(value, i18n.language)}
    </time>
  )
}
