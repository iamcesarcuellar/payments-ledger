import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { PageHeader } from '@/components/page-header'

export function NotFoundPage() {
  const { t } = useTranslation()
  return (
    <div>
      <PageHeader title={t('notFound.title')} description={t('notFound.body')} />
      <Link to="/" className="mt-6 inline-block text-sm font-medium text-accent-700 hover:underline">
        {t('notFound.back')}
      </Link>
    </div>
  )
}
