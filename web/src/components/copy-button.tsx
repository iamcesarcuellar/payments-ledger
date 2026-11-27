import { Check, Copy } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'

/**
 * Copies a text to the clipboard and says so for a moment. The browser offers the clipboard only on secure pages (https,
 * or the local machine); elsewhere the button says that the text has to be copied by hand.
 */
export function CopyButton({ text, label }: { text: string; label: string }) {
  const { t } = useTranslation()
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle')

  useEffect(() => {
    if (state !== 'copied') {
      return undefined
    }
    const timer = window.setTimeout(() => setState('idle'), 2000)
    return () => window.clearTimeout(timer)
  }, [state])

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text)
      setState('copied')
    } catch {
      setState('failed')
    }
  }

  return (
    <span className="inline-flex flex-wrap items-center gap-2" aria-live="polite">
      <Button variant="secondary" size="sm" onClick={() => void copy()}>
        {state === 'copied' ? <Check className="size-4" aria-hidden /> : <Copy className="size-4" aria-hidden />}
        {state === 'copied' ? t('common.copied') : label}
      </Button>
      {state === 'failed' && <span className="text-xs text-red-700">{t('common.copyFailed')}</span>}
    </span>
  )
}
