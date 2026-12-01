import { Check, Copy } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { cn } from '@/lib/cn'

/**
 * The one way the panel shows an identifier or a fingerprint: cut to its first and last characters so that it never
 * pushes its box, with the whole value for whoever reads it aloud or hovers it, and a button that copies it.
 */
export function Identifier({ value, className, full = false }: { value: string; className?: string; full?: boolean }) {
  const { t } = useTranslation()
  const [copied, setCopied] = useState(false)
  useEffect(() => {
    if (!copied) {
      return undefined
    }
    const timer = window.setTimeout(() => setCopied(false), 1500)
    return () => window.clearTimeout(timer)
  }, [copied])
  const short = full || value.length <= 14 ? value : `${value.slice(0, 8)}…${value.slice(-4)}`
  return (
    <span className={cn('inline-flex max-w-full min-w-0 items-center gap-1 align-middle', className)}>
      <span className={cn('font-mono text-xs text-neutral-800', full ? 'break-all' : 'truncate')} title={value}>
        <span aria-hidden={short !== value}>{short}</span>
        {short !== value && <span className="sr-only">{value}</span>}
      </span>
      <button
        type="button"
        aria-label={copied ? t('common.copied') : t('identifier.copy', { value })}
        className="shrink-0 rounded p-0.5 text-neutral-500 hover:bg-neutral-100 hover:text-neutral-800 focus-visible:outline-2 focus-visible:outline-accent-600"
        onClick={() => {
          void navigator.clipboard?.writeText(value).then(
            () => setCopied(true),
            () => setCopied(false),
          )
        }}
      >
        {copied ? <Check className="size-3.5" aria-hidden /> : <Copy className="size-3.5" aria-hidden />}
      </button>
    </span>
  )
}
