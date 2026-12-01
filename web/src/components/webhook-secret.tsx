import { useTranslation } from 'react-i18next'
import { CopyButton } from '@/components/copy-button'
import { Alert } from '@/components/ui/alert'

/**
 * A webhook's signing secret, shown the only time the panel has it: in the answer that created the webhook or rotated its
 * secret. Leaving the page loses it; a new one comes only from rotating the secret again.
 */
export function WebhookSecretAlert({ secret, rotated }: { secret: string; rotated: boolean }) {
  const { t } = useTranslation()
  return (
    <Alert tone="success">
      <p className="font-medium">{rotated ? t('webhooks.secret.rotated') : t('webhooks.secret.created')}</p>
      <div className="mt-2 flex flex-wrap items-center gap-3">
        <code className="rounded border border-emerald-200 bg-white px-2 py-1 font-mono text-xs break-all text-neutral-900">
          {secret}
        </code>
        <CopyButton text={secret} label={t('webhooks.secret.copy')} />
      </div>
      {rotated && <p className="mt-2">{t('webhooks.secret.rotatedNote')}</p>}
      <p className="mt-2">{t('webhooks.secret.once')}</p>
    </Alert>
  )
}
