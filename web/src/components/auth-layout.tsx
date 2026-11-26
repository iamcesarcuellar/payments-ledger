import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Card, CardBody } from '@/components/ui/card'

/** Frame of the sign-in and registration screens, with the notice that this is a demo with synthetic data. */
export function AuthLayout({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  const { t } = useTranslation()
  return (
    <div className="flex min-h-screen flex-col items-center justify-center px-4 py-12">
      <p className="mb-6 text-sm font-semibold tracking-tight text-neutral-900">{t('app.name')}</p>
      <Card className="w-full max-w-sm">
        <CardBody className="py-7">
          <h1 className="text-xl font-semibold text-neutral-900">{title}</h1>
          <p className="mt-1 mb-6 text-sm text-neutral-600">{subtitle}</p>
          {children}
        </CardBody>
      </Card>
      <div className="mt-6 max-w-sm text-center text-xs text-neutral-500">
        <p>{t('demo.notice')}</p>
        <p className="mt-1">{t('demo.credentials', { email: 'demo@example.com', password: 'password' })}</p>
      </div>
    </div>
  )
}
