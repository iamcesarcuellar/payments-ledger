import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { LanguageSwitcher } from '@/components/language-switcher'
import { Card, CardBody } from '@/components/ui/card'
import { useAuthSettings } from '@/lib/queries'

/**
 * Frame of the sign-in and registration screens, with the notice that this is a demo with synthetic data. The synthetic
 * sample accounts are named only where they exist, on the local stack. The language is chosen here too, before signing in.
 */
export function AuthLayout({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  const { t } = useTranslation()
  const settings = useAuthSettings()
  return (
    <div className="flex min-h-screen flex-col items-center justify-center px-4 py-12">
      <div className="mb-6 flex w-full max-w-sm items-center justify-between gap-3">
        <p className="text-sm font-semibold tracking-tight text-neutral-900">{t('app.name')}</p>
        <LanguageSwitcher />
      </div>
      <Card className="w-full max-w-sm">
        <CardBody className="py-7">
          <h1 className="text-xl font-semibold text-neutral-900">{title}</h1>
          <p className="mt-1 mb-6 text-sm text-neutral-600">{subtitle}</p>
          {children}
        </CardBody>
      </Card>
      <div className="mt-6 max-w-sm text-center text-xs text-neutral-500">
        <p>{t('demo.notice')}</p>
        {settings.data?.sampleAccounts === true && (
          <p className="mt-1">{t('demo.credentials', { email: 'demo@example.com', password: 'password' })}</p>
        )}
      </div>
    </div>
  )
}
